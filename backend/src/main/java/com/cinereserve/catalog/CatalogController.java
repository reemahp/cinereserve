package com.cinereserve.catalog;

import com.cinereserve.catalog.CatalogDtos.MovieDto;
import com.cinereserve.catalog.CatalogDtos.SeatMapDto;
import com.cinereserve.catalog.CatalogDtos.ShowDto;
import com.cinereserve.catalog.CatalogDtos.TheatreDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public, read-only endpoints (see SecurityConfig). */
@RestController
@RequestMapping("/api")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/cities")
    public List<String> cities() {
        return catalogService.cities();
    }

    @GetMapping("/theatres")
    public List<TheatreDto> theatres() {
        return catalogService.theatres();
    }

    @GetMapping("/movies")
    public List<MovieDto> movies(@RequestParam(required = false) String city,
                                 @RequestParam(required = false) String q) {
        return catalogService.movies(city, q);
    }

    @GetMapping("/movies/{id}")
    public MovieDto movie(@PathVariable Long id) {
        return catalogService.movie(id);
    }

    @GetMapping("/movies/{id}/shows")
    public List<ShowDto> shows(@PathVariable Long id, @RequestParam(required = false) String city) {
        return catalogService.showsForMovie(id, city);
    }

    @GetMapping("/shows/{id}/seats")
    public SeatMapDto seatMap(@PathVariable Long id) {
        return catalogService.seatMap(id);
    }
}
