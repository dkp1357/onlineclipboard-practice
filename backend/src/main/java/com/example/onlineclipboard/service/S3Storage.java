package com.example.onlineclipboard.service;

import com.example.onlineclipboard.config.S3Properties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Component
public class S3Storage {

    private final S3Client s3;
    private final S3Properties properties;

    public S3Storage(S3Client s3, S3Properties properties) {
        this.s3 = s3;
        this.properties = properties;
    }

    private String key(UUID id) {
        return "clips/" + id;
    }

    public void put(UUID id, InputStream input, long size, String contentType) {
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(this.properties.bucket())
                .key(key(id))
                .contentLength(size)
                .contentType(contentType)
                .build();
        this.s3.putObject(request, RequestBody.fromInputStream(input, size));
    }

    public ResponseInputStream<GetObjectResponse> get(UUID id) {
        return this.s3.getObject(GetObjectRequest.builder()
                .bucket(this.properties.bucket())
                .key(key(id))
                .build());
    }

    public void delete(UUID id) {
        try {
            this.s3.deleteObject(DeleteObjectRequest.builder()
                    .bucket(this.properties.bucket())
                    .key(key(id))
                    .build());
        }
        catch (RuntimeException _) {
            // ignore
        }
    }

    public void closeQuietly(InputStream input) {
        try {
            input.close();
        }
        catch (IOException _) {
            // ignore
        }
    }
}
