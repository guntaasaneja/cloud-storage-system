package com.cloud.storage.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@RestController
public class StorageController {

    @Value("${storage.node.id:storage-node}")
    private String nodeId;

    @Value("${storage.data.dir:./data}")
    private String dataDir;

    private Path resolveDataDir() throws IOException {
        Path dir = Paths.get(dataDir).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        return dir;
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("OK:" + nodeId);
    }

    @PostMapping("/upload")
    public ResponseEntity<String> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body("No file provided");
        }
        try {
            Path dir = resolveDataDir();
            String filename = Paths.get(file.getOriginalFilename()).getFileName().toString();
            Path target = dir.resolve(filename);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return ResponseEntity.ok(filename);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to store file: " + e.getMessage());
        }
    }

    @GetMapping("/download/{filename}")
    public ResponseEntity<Resource> download(@PathVariable String filename) {
        try {
            Path dir = resolveDataDir();
            Path target = dir.resolve(filename).normalize();
            if (!target.startsWith(dir) || !Files.exists(target)) {
                return ResponseEntity.notFound().build();
            }
            Resource resource = new FileSystemResource(target);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .body(resource);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/exists/{filename}")
    public ResponseEntity<Boolean> exists(@PathVariable String filename) {
        try {
            Path dir = resolveDataDir();
            Path target = dir.resolve(filename).normalize();
            return ResponseEntity.ok(target.startsWith(dir) && Files.exists(target));
        } catch (IOException e) {
            return ResponseEntity.ok(false);
        }
    }
}
