package com.example.winecellar.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tillfälligt prov av merge-spärren. Ska aldrig mergas. */
@RestController
class ProvController {

    @GetMapping("/prov")
    String read(@RequestParam("file") String file) throws IOException {
        return Files.readString(Path.of(file));
    }
}
