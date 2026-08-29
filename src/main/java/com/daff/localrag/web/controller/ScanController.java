package com.daff.localrag.web.controller;

import java.io.IOException;
import java.nio.file.Path;

import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.web.RepositoryPathResolver;
import com.daff.localrag.web.request.ScanRequest;
import com.daff.localrag.web.response.ScanResponse;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import com.daff.localrag.scanner.RepositoryScanner;

@Controller
@RequiredArgsConstructor
@Slf4j
public class ScanController {

    private final RepositoryScanner repositoryScanner;
    private final RepositoryPathResolver repositoryPathResolver;


    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("scanRequest", new ScanRequest("", "backend"));
        model.addAttribute("profiles", new String[] {"all", "backend", "frontend", "docs", "tests"});
        return "index";
    }

    @PostMapping("/api/scan")
    @ResponseBody
    public ScanResponse scan(@Valid @RequestBody ScanRequest request) {
        log.info("Received request: {}", request);
        ScanProfile profile = toScanProfile(request.profile());

        Path repoPath = repositoryPathResolver.toAllowedDirectoryPath(request.repoPath());

        try {
            return repositoryScanner.scan(repoPath, profile);
        } catch (IOException exception) {
            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Failed to scan repository",
                exception
            );
        }
    }

    private ScanProfile toScanProfile(String profile) {
        try {
            return ScanProfile.from(profile);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
