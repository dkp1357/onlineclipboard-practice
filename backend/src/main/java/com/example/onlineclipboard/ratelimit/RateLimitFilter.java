package com.example.onlineclipboard.ratelimit;

import com.example.onlineclipboard.config.RateLimitProperties;
import com.example.onlineclipboard.expection.ApiException;
import com.example.onlineclipboard.helper.Blocklist;
import com.example.onlineclipboard.helper.ClientIpResolver;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10) // leave room for spring's own filters
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Pattern LOOKUP_PATH = Pattern.compile("^/api/clips/\\d{4}/(meta|access)$");

    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;
    private final Blocklist blocklist;
    private final ClientIpResolver clientIpResolver;

    public RateLimitFilter(RateLimiter rateLimiter, RateLimitProperties properties,
                           Blocklist blocklist, ClientIpResolver clientIpResolver) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.blocklist = blocklist;
        this.clientIpResolver = clientIpResolver;
    }

    private record Route(boolean create, boolean lookup) {
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/clips");
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String title,
                              String detail, Long retryAfter) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        if (retryAfter != null) {
            response.setHeader("Retry-After", Long.toString(Math.max(1, retryAfter)));
        }
        response.getWriter().write("""
				{"type":"about:blank","title":"%s","status":%d,"detail":"%s"}
				""".formatted(title, status.value(), detail).trim());
    }

    private Long retryAfterSeconds(ApiException ex) {
        String value = ex.getHeaders().get("Retry-After");
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value);
        }
        catch (NumberFormatException ignored) {
            return null;
        }
    }

    private long retryAfterSeconds(long nanos) {
        if (nanos <= 0) {
            return 1;
        }
        long seconds = TimeUnit.NANOSECONDS.toSeconds(nanos);
        return Math.max(1, seconds + (nanos % TimeUnit.SECONDS.toNanos(1) == 0 ? 0 : 1));
    }

    private void writeRateLimited(HttpServletResponse response, ConsumptionProbe probe)
            throws IOException {
        long retryAfter = retryAfterSeconds(probe.getNanosToWaitForRefill());
        writeProblem(response, HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests",
                "Rate limit exceeded", retryAfter);
    }

    private Route route(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if ("POST".equals(method) && "/api/clips".equals(path)) {
            return new Route(true, false);
        }
        if (LOOKUP_PATH.matcher(path).matches()
                && ("GET".equals(method) || "POST".equals(method))) {
            return new Route(false, true);
        }
        return null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        Route route = route(request);
        if (route == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String ip = this.clientIpResolver.resolve(request);
        if (this.blocklist.isBlocked(ip)) {
            writeProblem(response, HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests",
                    "Too many failed lookups; try again later",
                    this.properties.blockDuration().toSeconds());
            return;
        }

        try {
            if (route.create()) {
                ConsumptionProbe create = this.rateLimiter.consume("rl:create:" + ip,
                        this.properties.createCapacity(),
                        this.properties.createRefillPerMinute(), false);
                if (!create.isConsumed()) {
                    writeRateLimited(response, create);
                    return;
                }
                ConsumptionProbe global = this.rateLimiter.consume("rl:create:global",
                        this.properties.globalCreateCapacity(),
                        this.properties.globalCreateRefillPerMinute(), false);
                if (!global.isConsumed()) {
                    writeRateLimited(response, global);
                    return;
                }
            }
            else {
                ConsumptionProbe lookup = this.rateLimiter.consume("rl:lookup:" + ip,
                        this.properties.lookupCapacity(),
                        this.properties.lookupRefillPerMinute(), true);
                if (!lookup.isConsumed()) {
                    writeRateLimited(response, lookup);
                    return;
                }
            }

            filterChain.doFilter(request, response);

            if (route.lookup() && (response.getStatus() == 404 || response.getStatus() == 403)) {
                ConsumptionProbe failed = this.rateLimiter.consume("rl:fail:" + ip,
                        this.properties.failedCapacity(),
                        this.properties.failedRefillPerMinute(), true);
                if (!failed.isConsumed()) {
                    this.blocklist.block(ip, this.properties.blockDuration());
                }
            }
        }
        catch (ApiException ex) {
            writeProblem(response, ex.getStatus(), ex.getTitle(), ex.getMessage(),
                    retryAfterSeconds(ex));
        }
    }
}
