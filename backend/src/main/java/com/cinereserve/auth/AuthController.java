package com.cinereserve.auth;

import com.cinereserve.auth.AuthDtos.AuthResponse;
import com.cinereserve.auth.AuthDtos.LoginRequest;
import com.cinereserve.auth.AuthDtos.RegisterRequest;
import com.cinereserve.auth.AuthDtos.UserDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** Returns the user behind the token. The frontend calls this on page reload to restore the session. */
    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal AuthUser principal) {
        return authService.me(principal.id());
    }
}
