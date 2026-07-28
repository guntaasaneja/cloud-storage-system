package com.cloud.loadbalancer.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
public class LoadBalancerController {

    private final RestTemplate restTemplate;
    private final AtomicInteger roundRobinCounter = new AtomicInteger(0);

    @Value("${storage.nodes}")
    private String storageNodesConfig;

    @Value("${metadata.service.url:http://localhost:8083}")
    private String metadataServiceUrl;

    public LoadBalancerController(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    private List<String> storageNodes() {
        return List.of(storageNodesConfig.split(","));
    }

    private String nextNode() {
        List<String> nodes = storageNodes();
        int index = Math.floorMod(roundRobinCounter.getAndIncrement(), nodes.size());
        return nodes.get(index);
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("OK:load-balancer");
    }

    @PostMapping("/upload")
    public ResponseEntity<String> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body("No file provided");
        }

        List<String> nodes = storageNodes();
        RestClientException lastError = null;

        // Try nodes starting at the round-robin pick, fail over if one node is down
        for (int attempt = 0; attempt < nodes.size(); attempt++) {
            String node = nextNode();
            try {
                String filename = forwardUpload(node, file);
                registerMetadataQuietly(filename, file, node);
                return ResponseEntity.ok("Stored:" + filename);
            } catch (RestClientException e) {
                lastError = e;
            }
        }

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body("All storage nodes unavailable: " + (lastError != null ? lastError.getMessage() : "unknown error"));
    }

    private String forwardUpload(String nodeBaseUrl, MultipartFile file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        try {
            ByteArrayResource resource = new ByteArrayResource(file.getBytes()) {
                @Override
                public String getFilename() {
                    return file.getOriginalFilename();
                }
            };
            body.add("file", resource);
        } catch (Exception e) {
            throw new RestClientException("Unable to read uploaded file", e);
        }

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(
                nodeBaseUrl + "/upload", requestEntity, String.class);

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new RestClientException("Storage node rejected upload: " + response.getStatusCode());
        }
        return response.getBody();
    }

    private void registerMetadataQuietly(String filename, MultipartFile file, String node) {
        try {
            String checksum = md5(file.getBytes());
            Map<String, Object> payload = Map.of(
                    "filename", filename,
                    "size", file.getSize(),
                    "checksum", checksum,
                    "location", node + "/data/" + filename
            );
            restTemplate.postForEntity(metadataServiceUrl + "/meta", payload, String.class);
        } catch (Exception e) {
            // Metadata registration is best-effort; the upload itself already succeeded.
        }
    }

    private String md5(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "unknown";
        }
    }

    @GetMapping("/download/{filename}")
    public ResponseEntity<byte[]> download(@PathVariable String filename) {
        for (String node : storageNodes()) {
            try {
                ResponseEntity<byte[]> response = restTemplate.getForEntity(
                        node + "/download/" + filename, byte[].class);
                if (response.getStatusCode().is2xxSuccessful()) {
                    return ResponseEntity.ok()
                            .contentType(MediaType.APPLICATION_OCTET_STREAM)
                            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                            .body(response.getBody());
                }
            } catch (HttpClientErrorException.NotFound notFound) {
                // try next node
            } catch (RestClientException e) {
                // node unreachable, try next node
            }
        }
        return ResponseEntity.notFound().build();
    }
}
