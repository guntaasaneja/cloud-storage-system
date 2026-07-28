package com.cloud.gateway.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Spring Cloud Gateway's declarative routes proxy raw bytes and are reliable for
 * simple GET/JSON traffic, but multipart/form-data bodies can be dropped when
 * relayed through the generic Netty routing filter to a downstream servlet
 * service. To guarantee file uploads work, this endpoint receives the file
 * reactively via WebFlux's native multipart support and re-issues it to the
 * load balancer using WebClient, which handles multipart bodies correctly.
 */
@RestController
public class StorageUploadProxyController {

    private final WebClient webClient;

    public StorageUploadProxyController(@Value("${load-balancer.uri}") String loadBalancerUri) {
        this.webClient = WebClient.builder().baseUrl(loadBalancerUri).build();
    }

    @PostMapping(value = "/storage/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<ResponseEntity<String>> upload(@RequestPart("file") FilePart filePart) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("file", filePart).filename(filePart.filename());

        return webClient.post()
                .uri("/upload")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .toEntity(String.class)
                .map(response -> ResponseEntity.status(response.getStatusCode()).body(response.getBody()))
                .onErrorResume(e -> Mono.just(
                        ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                                .body("Upload failed: " + e.getMessage())));
    }
}