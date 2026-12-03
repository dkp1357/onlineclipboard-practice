package com.example.onlineclipboard.helper;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Component
public class ClientIpResolver {

    private boolean looksLikeIp(String value) {
        if (value.indexOf(':') >= 0) {
            return value.matches("[0-9a-fA-F:.]+");
        }
        return value.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    private String formatIpv6Prefix(byte[] bytes) {
        StringBuilder prefix = new StringBuilder();
        for (int group = 0; group < 4; group++) {
            if (group > 0) {
                prefix.append(':');
            }
            int high = bytes[group * 2] & 0xFF;
            int low = bytes[group * 2 + 1] & 0xFF;
            prefix.append(Integer.toHexString((high << 8) | low));
        }
        return prefix.append("::").toString();
    }

    private String normalize(String candidate) {
        String ip = candidate.trim();
        if (ip.startsWith("[") && ip.contains("]")) {
            ip = ip.substring(1, ip.indexOf(']'));
        }
        if (!looksLikeIp(ip)) {
            return ip;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            byte[] bytes = address.getAddress();
            if (bytes.length == 16) {
                return formatIpv6Prefix(bytes) + "/64";
            }
            return address.getHostAddress();
        }
        catch (UnknownHostException ex) {
            return ip;
        }
    }

    public String resolve(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            String candidate = parts[parts.length - 1].trim();
            if (!candidate.isEmpty()) {
                return normalize(candidate);
            }
        }
        return normalize(request.getRemoteAddr());
    }
}
