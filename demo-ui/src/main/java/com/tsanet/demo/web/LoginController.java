package com.tsanet.demo.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The gate's browser sign-in (tsanetgit/Connect_SDK#196). Both routes are behind the gate, so the
 * login a request carries has been checked by the time it arrives here. The logout filter in
 * {@code SecurityConfig} ends the session this starts.
 */
@RestController
public class LoginController {

    public static final String PATH = "/api/login";

    /** The gate login a request carries; {@code login} is null when it carries none, as with the gate off. */
    public record GateLogin(String login) {
    }

    private final SecurityContextRepository sessions = new HttpSessionSecurityContextRepository();

    @GetMapping(PATH)
    public GateLogin login(Principal login) {
        return new GateLogin(login == null ? null : login.getName());
    }

    /**
     * Keeps the request's login in a new session, so the browser's later requests carry a cookie
     * and no password. The sign-in page sends the login in an {@code Authorization} header: no body
     * is read here or on the way here. A session the browser already had is ended first, whoever
     * it was for, and never counts as the login: {@code SecurityConfig} sets it aside for this
     * route, so the header alone is checked. With the gate off there is no login to keep, and no
     * session is made.
     */
    @PostMapping(PATH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signIn(HttpServletRequest request, HttpServletResponse response) {
        if (request.getUserPrincipal() == null) {
            return;
        }
        HttpSession earlier = request.getSession(false);
        if (earlier != null) {
            earlier.invalidate();
        }
        sessions.saveContext(SecurityContextHolder.getContext(), request, response);
    }
}
