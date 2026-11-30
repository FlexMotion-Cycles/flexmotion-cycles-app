package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.dto.LoginRequest;
import pt.ua.tqs.flexmotion_cycles.dto.LoginResponse;
import pt.ua.tqs.flexmotion_cycles.services.LoginService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** Public account endpoints: they are called without a token (US-01). */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final LoginService loginService;
    private final TokenService tokenService;

    public AuthController(LoginService loginService, TokenService tokenService) {
        this.loginService = loginService;
        this.tokenService = tokenService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        User user = loginService.login(request.email(), request.password());
        return LoginResponse.from(tokenService.issue(user), user);
    }
}