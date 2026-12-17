package com.cinereserve.catalog;

import com.cinereserve.catalog.CatalogDtos.CreateMovieRequest;
import com.cinereserve.catalog.CatalogDtos.CreateScreenRequest;
import com.cinereserve.catalog.CatalogDtos.CreateShowRequest;
import com.cinereserve.catalog.CatalogDtos.CreateTheatreRequest;
import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.ScreenDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import com.cinereserve.catalog.CatalogDtos.TheatreDto;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Only reachable with role ADMIN (see SecurityConfig). Theatres with screens: use the public GET /api/theatres. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/movies")
    public List<MovieDto> movies() {
        return adminService.allMovies();
    }

    @PostMapping("/movies")
    public ResponseEntity<MovieDto> createMovie(@Valid @RequestBody CreateMovieRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createMovie(request));
    }

    @PutMapping("/movies/{id}")
    public MovieDto updateMovie(@PathVariable Long id, @Valid @RequestBody CreateMovieRequest request) {
        return adminService.updateMovie(id, request);
    }

    @PostMapping("/theatres")
    public ResponseEntity<TheatreDto> createTheatre(@Valid @RequestBody CreateTheatreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createTheatre(request));
    }

    @PostMapping("/theatres/{id}/screens")
    public ResponseEntity<ScreenDto> createScreen(@PathVariable Long id, @Valid @RequestBody CreateScreenRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createScreen(id, request));
    }

    @GetMapping("/shows")
    public List<ShowDto> shows(@RequestParam(defaultValue = "7") int days) {
        return adminService.upcomingShows(Math.max(1, Math.min(days, 60)));
    }

    @PostMapping("/shows")
    public ResponseEntity<ShowDto> scheduleShow(@Valid @RequestBody CreateShowRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.scheduleShow(request));
    }

    @DeleteMapping("/shows/{id}")
    public ResponseEntity<Void> deleteShow(@PathVariable Long id) {
        adminService.deleteShow(id);
        return ResponseEntity.noContent().build();
    }
}
