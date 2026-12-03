package com.example.onlineclipboard.controller;

import com.example.onlineclipboard.dto.Dto;
import com.example.onlineclipboard.entity.ClipKind;
import com.example.onlineclipboard.expection.ApiException;
import com.example.onlineclipboard.helper.ClientIpResolver;
import com.example.onlineclipboard.service.ClipService;
import com.example.onlineclipboard.service.S3Storage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/clips")
@Validated
public class ClipController {

    private final ClipService service;
    private final S3Storage storage;
    private final ClientIpResolver clientIpResolver;

    public ClipController(ClipService service, S3Storage storage, ClientIpResolver clientIpResolver) {
        this.service = service;
        this.storage = storage;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.ClipCreatedResponse create(
            @RequestParam(required = false) String text,
            @RequestPart(required = false) MultipartFile file,
            @RequestParam(name = "ttl_minutes", defaultValue = "10") @Min(1) @Max(60) int ttlMinutes,
            @RequestParam(required = false) String password,
            @RequestParam(name = "burn_after_read", defaultValue = "false") boolean burnAfterRead,
            HttpServletRequest request) {
        return this.service.create(text, file, ttlMinutes, password, burnAfterRead,
                this.clientIpResolver.resolve(request));
    }

    @GetMapping("/{code}/meta")
    public Dto.ClipMetaResponse metadata(
            @PathVariable @Pattern(regexp = "\\d{4}") String code) {
        return this.service.metadata(code);
    }

    @PostMapping("/{code}/access")
    public ResponseEntity<?> access(
            @PathVariable @Pattern(regexp = "\\d{4}") String code,
            @RequestBody(required = false) Dto.AccessRequest body) {
        ClipService.AccessResult result = this.service.access(code,
                body == null ? null : body.password());
        Dto.ClipContent content = result.content();

        if (content.kind() == ClipKind.TEXT) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(new Dto.ClipAccessResponse("TEXT", content.textContent()));
        }

        ResponseInputStream<GetObjectResponse> stream;
        try {
            stream = this.storage.get(result.clipId());
        }
        catch (NoSuchKeyException ex) {
            throw ApiException.notFound();
        }

        InputStream bodyToWrite = new FilterInputStream(stream) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                }
                finally {
                    if (result.burnAfterRead()) {
                        ClipController.this.storage.delete(result.clipId());
                    }
                }
            }
        };

        InputStreamResource resource = new InputStreamResource(bodyToWrite) {
            @Override
            public long contentLength() {
                return content.sizeBytes();
            }
        };

        String fileName = content.fileName() == null ? "download" : content.fileName();
        String disposition = ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build()
                .toString();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(content.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(resource);
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable @Pattern(regexp = "\\d{4}") String code,
            @RequestHeader("X-Owner-Token") String ownerToken) {
        this.service.delete(code, ownerToken);
    }
}
