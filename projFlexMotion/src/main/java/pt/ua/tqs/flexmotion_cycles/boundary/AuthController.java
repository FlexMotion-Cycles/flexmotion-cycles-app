package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.dto.EmailConfirmationRequest;
import pt.ua.tqs.flexmotion_cycles.dto.LoginRequest;
import pt.ua.tqs.flexmotion_cycles.dto.LoginResponse;
import pt.ua.tqs.flexmotion_cycles.dto.SignUpRequest;
import pt.ua.tqs.flexmotion_cycles.dto.UserResponse;
import pt.ua.tqs.flexmotion_cycles.services.AccountService;
import pt.ua.tqs.flexmotion_cycles.services.LoginService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** Public account endpoints: they are called without a token (US-01). */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AccountService accountService;
    private final LoginService loginService;
    private final TokenService tokenService;

    public AuthController(AccountService accountService, LoginService loginService,
            TokenService tokenService) {
        this.accountService = accountService;
        this.loginService = loginService;
        this.tokenService = tokenService;
    }

    /** Creates the account and emails the confirmation link; the email is not verified yet. */
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse signUp(@Valid @RequestBody SignUpRequest request) {
        return UserResponse.from(accountService.register(request.name(), request.email(),
                request.birthDate(), request.password()));
    }

    /** Called by the page the link opens; a POST, so mail scanners do not use the link up. */
    @PostMapping("/confirm-email")
    public UserResponse confirmEmail(@Valid @RequestBody EmailConfirmationRequest request) {
        return UserResponse.from(accountService.confirmEmail(request.token()));
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        User user = loginService.login(request.email(), request.password());
        return LoginResponse.from(tokenService.issue(user), user);
    }
}