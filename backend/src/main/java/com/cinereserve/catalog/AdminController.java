package com.cinereserve.catalog;

import com.cinereserve.catalog.CatalogDtos.CreateMovieRequest;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Only reachable with role ADMIN (see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/movies")
    public ResponseEntity<MovieDto> createMovie(@Valid @RequestBody CreateMovieRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createMovie(request));
    }

    @PostMapping("/shows")
    public ResponseEntity<ShowDto> scheduleShow(@Valid @RequestBody CreateShowRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.scheduleShow(request));
    }
}
