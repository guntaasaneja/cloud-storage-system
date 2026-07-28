package com.cloud.metadata.controller;

import com.cloud.metadata.model.FileMeta;
import com.cloud.metadata.repository.FileMetaRepo;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/meta")
public class MetadataController {

    private final FileMetaRepo repo;

    public MetadataController(FileMetaRepo repo) {
        this.repo = repo;
    }

    @PostMapping
    public ResponseEntity<FileMeta> create(@Valid @RequestBody FileMeta fileMeta) {
        fileMeta.setId(null);
        FileMeta saved = repo.save(fileMeta);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/{id}")
    public ResponseEntity<FileMeta> get(@PathVariable Long id) {
        return repo.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping
    public ResponseEntity<List<FileMeta>> list() {
        return ResponseEntity.ok(repo.findAll());
    }
}
