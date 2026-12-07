package com.tsanet.demo.config;

import com.tsanet.demo.web.JwksController;
import com.tsanet.demo.web.LoginController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.function.Supplier;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(DemoAuthProperties.class)
public class SecurityConfig {

    static final String CSRF_REFUSED = "{\"error\":\"The request's cross-site protection token is missing or out of date."
        + " Reload the page and try again.\"}";
    static final String FORBIDDEN = "{\"error\":\"Forbidden\"}";
    static final String NO_LOGIN = "{\"error\":\"You are not signed in to the demo. Reload the page to sign in.\"}";
    static final String LOGIN_PAGE = "/login.html";

    /**
     * Writes the 403 directly, for a CSRF refusal or any other access denial; only the first asks for a
     * reload. CsrfFilter runs before the Basic filter, so sendError's dispatch to /error would be
     * unauthenticated and answer 401, which tells the page it has no login.
     */
    static void refuse(HttpServletRequest request, HttpServletResponse response, AccessDeniedException denied)
            throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(denied instanceof CsrfException ? CSRF_REFUSED : FORBIDDEN);
    }

    /**
     * Answers a request that has no valid login (tsanetgit/Connect_SDK#196). A browser opening a page
     * is sent to the sign-in page; anything else gets a 401. Neither carries a Basic challenge: a
     * browser that is challenged keeps the login it is given and sends it again on every visit, which
     * no Logout can undo. A request that sent an {@code Authorization} header never gets the redirect,
     * so a script reads its own failure. The redirect is relative, so it holds behind a proxy that ends TLS.
     */
    static void askForLogin(HttpServletRequest request, HttpServletResponse response, AuthenticationException failed)
            throws IOException {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        if (HttpMethod.GET.matches(request.getMethod()) && accept != null && accept.contains(MediaType.TEXT_HTML_VALUE)
            && request.getHeader(HttpHeaders.AUTHORIZATION) == null) {
            response.setStatus(HttpStatus.FOUND.value());
            response.setHeader(HttpHeaders.LOCATION, LOGIN_PAGE);
            return;
        }
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(NO_LOGIN);
    }

    /** What {@code csrf.spa()} does for the page's cookie, except that it reads the token from the header alone. */
    static final class HeaderOnlyCsrfHandler implements CsrfTokenRequestHandler {
        private final XorCsrfTokenRequestAttributeHandler attribute = new XorCsrfTokenRequestAttributeHandler();

        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> token) {
            attribute.handle(request, response, token);
            token.get(); // renders the cookie on every response, so the page always has one to read
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
            return request.getHeader(token.getHeaderName());
        }
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, DemoAuthProperties auth, Workspaces workspaces)
            throws Exception {
        // The session cookie is SameSite=Lax (application.yml), which a browser that honors it keeps off
        // another site's form. The token is the check that doesn't rest on that, and the only one with
        // the gate off. fetchJson in app.js sends the cookie's token as a header.
        // The header alone: reading the form's parameter would read the whole body before the login check.
        http.csrf(csrf -> csrf.spa().csrfTokenRequestHandler(new HeaderOnlyCsrfHandler()));
        // The gate never replays a request, and saving one reads its parameters, so its whole body.
        http.requestCache(cache -> cache.disable());
        http.exceptionHandling(handling -> handling.accessDeniedHandler(SecurityConfig::refuse));
        if (auth.enabled()) {
            http.authorizeHttpRequests(a -> a
                    // The published public keys are read by partners' key fetchers, which hold no login.
                    .requestMatchers(HttpMethod.GET, "/healthz", JwksController.PATH).permitAll()
                    // The sign-in page and what it shows, for a browser that has no login yet.
                    .requestMatchers(HttpMethod.GET, LOGIN_PAGE, "/styles.css", "/assets/tsanet-logo.png").permitAll()
                    .anyRequest().authenticated())
                // The Basic filter is the one place a login is checked. A script sends one with every
                // request and gets no session. The sign-in page sends one once, to LoginController,
                // which keeps it in a session for the browser.
                .httpBasic(basic -> basic.authenticationEntryPoint(SecurityConfig::askForLogin))
                .exceptionHandling(handling -> handling.authenticationEntryPoint(SecurityConfig::askForLogin))
                // Ends the browser's session. The filter answers its path before any login check, so
                // a POST there with no login answers 204 too, with nothing to end.
                .logout(logout -> logout
                    .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                    .deleteCookies("JSESSIONID"));
            // A sign-in is judged on the login it sends, never on a session the browser already has:
            // the Basic filter skips its check for a username the request is already signed in as,
            // so a wrong password for that login would pass. Setting the session's login aside here
            // ends nothing; a sign-in that is refused leaves the browser signed in as it was.
            RequestMatcher signIn = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, LoginController.PATH);
            http.addFilterBefore((request, response, chain) -> {
                if (signIn.matches((HttpServletRequest) request)) {
                    SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
                }
                chain.doFilter(request, response);
            }, BasicAuthenticationFilter.class);
            // The guest login and every workspace login are held to the guest's limit.
            boolean anyLimited = workspaces.all().stream()
                .anyMatch(workspace -> workspace.logins().stream().anyMatch(Workspaces.Login::limitedUploads));
            if (anyLimited) {
                http.addFilterAfter(new GuestUploadLimitFilter(auth.guestMaxUploadBytes()), BasicAuthenticationFilter.class);
            }
        } else {
            // With no gate there is no login to end, so nothing answers the logout filter's path.
            http.logout(logout -> logout.disable());
            // And nobody signs in: the sign-in page, opened by its address, sends the browser to the demo.
            http.addFilterBefore((request, response, chain) -> {
                HttpServletRequest asked = (HttpServletRequest) request;
                if (HttpMethod.GET.matches(asked.getMethod()) && LOGIN_PAGE.equals(asked.getRequestURI())) {
                    ((HttpServletResponse) response).setStatus(HttpStatus.FOUND.value());
                    ((HttpServletResponse) response).setHeader(HttpHeaders.LOCATION, "/");
                    return;
                }
                chain.doFilter(request, response);
            }, AuthorizationFilter.class);
            http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
        }
        return http.build();
    }

    /**
     * Every workspace's logins; with the gate off there are none. Which workspace a login opens is
     * {@link Workspaces#current()}'s to say.
     */
    @Bean
    public UserDetailsService demoUsers(Workspaces workspaces) {
        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        var users = new ArrayList<UserDetails>();
        for (Workspaces.Workspace workspace : workspaces.all()) {
            for (Workspaces.Login login : workspace.logins()) {
                var user = User.builder().username(login.username()).password(encoder.encode(login.password()));
                // Same role on purpose: the gate is the only perimeter (tsanetgit/Connect_SDK#148).
                // A limited login gets the same role, and a marker only GuestUploadLimitFilter reads.
                users.add(login.limitedUploads()
                    ? user.authorities("ROLE_DEMO", GuestUploadLimitFilter.LIMITED_UPLOADS).build()
                    : user.roles("DEMO").build());
            }
        }
        return new InMemoryUserDetailsManager(users);
    }
}
