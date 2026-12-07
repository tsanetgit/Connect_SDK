package com.tsanet.demo.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The gate's browser sign-in and Logout over a real connection (tsanetgit/Connect_SDK#196), with two
 * configured workspaces. A browser is stood in for by the cookies it would hold: the session cookie
 * a sign-in answers with, and a made-up CSRF pair, which is all the cookie-and-header check compares.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "tsanet.demo.auth.username=operator",
    "tsanet.demo.auth.password=op",
    "tsanet.demo.auth.guest.max-upload-bytes=64",  // small, so a short body shows which logins are held to it
    "tsanet.demo.workspaces.definitions="
        + "[{\"name\": \"team-a\", \"username\": \"team-a\", \"password\": \"a-gate-pw\"},"
        + " {\"name\": \"team-b\", \"username\": \"team-b\", \"password\": \"b-gate-pw\"}]",
    "tsanet.demo.data-dir=${java.io.tmpdir}/tsanet-demo-session-test-${random.uuid}"
})
class GateSessionTest {

    private static final String TOKEN = "made-up-token";
    private static final String TEAM_A = basic("team-a", "a-gate-pw");
    private static final String TEAM_B = basic("team-b", "b-gate-pw");

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** One request. {@code session} is a session cookie or null, {@code authorization} a Basic header or null. */
    private HttpResponse<String> send(String method, String path, String session, String authorization, String accept,
                                      String json) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .header("X-XSRF-TOKEN", TOKEN)
            .header("Cookie", "XSRF-TOKEN=" + TOKEN + (session == null ? "" : "; " + session))
            .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (accept != null) {
            request.header("Accept", accept);
        }
        if (json != null) {
            request.header("Content-Type", "application/json");
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String session) throws Exception {
        return send("GET", path, session, null, null, null);
    }

    private static String sessionCookieSet(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream()
            .filter(cookie -> cookie.startsWith("JSESSIONID=") && !cookie.startsWith("JSESSIONID=;"))
            .findFirst().orElse(null);
    }

    /** Signs in the way login.html does, and returns the session cookie as a browser would send it back. */
    private String signIn(String authorization) throws Exception {
        HttpResponse<String> answer = send("POST", "/api/login", null, authorization, null, null);
        assertThat(answer.statusCode()).isEqualTo(204);
        String cookie = sessionCookieSet(answer);
        assertThat(cookie).as("a sign-in answers with a session cookie").isNotNull();
        return cookie.substring(0, cookie.indexOf(';'));
    }

    @Test
    void aBrowserOpeningAPageWithNoLoginIsSentToTheSignInPage() throws Exception {
        HttpResponse<String> answer = send("GET", "/", null, null, "text/html,application/xhtml+xml,*/*;q=0.8", null);

        assertThat(answer.statusCode()).isEqualTo(302);
        assertThat(answer.headers().firstValue("Location")).contains(SecurityConfig.LOGIN_PAGE);
        assertThat(answer.headers().firstValue("WWW-Authenticate")).isEmpty();
        assertThat(sessionCookieSet(answer)).isNull();
    }

    /** No Basic challenge on any of them: a browser that is challenged keeps the login and Logout can't end it. */
    @Test
    void anythingElseWithNoLoginIsA401WithNoChallenge() throws Exception {
        HttpResponse<String> api = get("/api/settings", null);
        assertThat(api.statusCode()).isEqualTo(401);
        assertThat(api.body()).isEqualTo(SecurityConfig.NO_LOGIN);
        assertThat(api.headers().firstValue("WWW-Authenticate")).isEmpty();

        // What a script that sends no Accept, or curl's "*/*", gets for the page itself.
        assertThat(get("/", null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/", null, null, "*/*", null).statusCode()).isEqualTo(401);

        // A wrong Basic login is told so, even when it asks for a page.
        HttpResponse<String> wrong = send("GET", "/", null, basic("team-a", "wrong"), "text/html", null);
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(wrong.headers().firstValue("WWW-Authenticate")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/login.html", "/styles.css", "/assets/tsanet-logo.png"})
    void theSignInPageAndWhatItShowsNeedNoLogin(String path) throws Exception {
        assertThat(get(path, null).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/index.html", "/app.js", "/api/login"})
    void theRestOfTheDemoStaysBehindTheGate(String path) throws Exception {
        assertThat(get(path, null).statusCode()).isEqualTo(401);
    }

    /** What {@code curl -u} does: the login with every request, and no session left behind. */
    @Test
    void aBasicLoginWithEachRequestStillWorksAndStartsNoSession() throws Exception {
        HttpResponse<String> answer = send("GET", "/api/login", null, TEAM_A, null, null);

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).isEqualTo("{\"login\":\"team-a\"}");
        assertThat(answer.headers().allValues("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("JSESSIONID"));

        HttpResponse<String> settings = send("GET", "/api/settings", null, TEAM_A, null, null);
        assertThat(settings.statusCode()).isEqualTo(200);
        assertThat(settings.headers().allValues("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("JSESSIONID"));
    }

    @Test
    void theSessionCookieIsForThisSiteOverTlsAndNotForScripts() throws Exception {
        String cookie = sessionCookieSet(send("POST", "/api/login", null, TEAM_A, null, null));

        assertThat(cookie).contains("Secure").contains("HttpOnly").contains("SameSite=Lax");
    }

    @Test
    void aWrongPasswordAtSignInIsRefusedAndStartsNoSession() throws Exception {
        HttpResponse<String> answer = send("POST", "/api/login", null, basic("team-a", "wrong"), null, null);

        assertThat(answer.statusCode()).isEqualTo(401);
        assertThat(sessionCookieSet(answer)).isNull();
    }

    @Test
    void afterLogoutTheNextLoginOpensItsOwnWorkspace() throws Exception {
        String a = signIn(TEAM_A);
        assertThat(get("/api/login", a).body()).isEqualTo("{\"login\":\"team-a\"}");
        // Team A moves its workspace to DEV; every workspace starts on BETA.
        assertThat(send("POST", "/api/settings/environment", a, null, null, "{\"environment\":\"dev\"}").statusCode()).isEqualTo(200);
        assertThat(get("/api/settings", a).body()).contains("\"activeEnvironment\":\"dev\"");

        assertThat(send("POST", "/logout", a, null, null, null).statusCode()).isEqualTo(204);

        // The cookie the browser held opens nothing now, and the page asks for a login again.
        assertThat(get("/api/settings", a).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/", a, null, "text/html", null).statusCode()).isEqualTo(302);

        String b = signIn(TEAM_B);
        assertThat(get("/api/login", b).body()).isEqualTo("{\"login\":\"team-b\"}");
        assertThat(get("/api/settings", b).body()).contains("\"activeEnvironment\":\"beta\"");

        // Team A's workspace is as it left it.
        assertThat(get("/api/settings", signIn(TEAM_A)).body()).contains("\"activeEnvironment\":\"dev\"");
    }

    @Test
    void signingInAgainEndsTheSessionTheBrowserHad() throws Exception {
        String a = signIn(TEAM_A);

        HttpResponse<String> answer = send("POST", "/api/login", a, TEAM_B, null, null);
        assertThat(answer.statusCode()).isEqualTo(204);
        String cookie = sessionCookieSet(answer);
        String b = cookie.substring(0, cookie.indexOf(';'));

        assertThat(b).isNotEqualTo(a);
        assertThat(get("/api/login", b).body()).isEqualTo("{\"login\":\"team-b\"}");
        assertThat(get("/api/login", a).statusCode()).isEqualTo(401);
    }

    /**
     * A sign-in is judged on the login it sends, never on the session that comes with it. Left to
     * itself, the Basic filter skips its check for a username the request is already signed in as.
     */
    @Test
    void aSignInIsJudgedOnTheLoginItSendsNotOnASessionItHas() throws Exception {
        String a = signIn(TEAM_A);

        HttpResponse<String> wrong = send("POST", "/api/login", a, basic("team-a", "wrong"), null, null);
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(sessionCookieSet(wrong)).isNull();

        HttpResponse<String> none = send("POST", "/api/login", a, null, null, null);
        assertThat(none.statusCode()).isEqualTo(401);
        assertThat(sessionCookieSet(none)).isNull();

        // A sign-in that was refused ends nothing: the browser is still signed in as it was.
        assertThat(get("/api/login", a).body()).isEqualTo("{\"login\":\"team-a\"}");
    }

    /** The upload limit follows the login, however the request carries it: a session is held to it as a header is. */
    @Test
    void aSignedInWorkspaceLoginIsHeldToTheUploadLimit() throws Exception {
        String overTheLimit = "{\"environment\":\"beta\"}" + " ".repeat(100);

        HttpResponse<String> workspace = send("POST", "/api/settings/environment", signIn(TEAM_A), null, null, overTheLimit);
        assertThat(workspace.statusCode()).isEqualTo(413);
        assertThat(workspace.body()).contains(GuestUploadLimitFilter.OVER_THE_LIMIT);

        // The operator's login has no such limit, signed in the same way.
        String operator = signIn(basic("operator", "op"));
        assertThat(send("POST", "/api/settings/environment", operator, null, null, overTheLimit).statusCode()).isEqualTo(200);
    }

    /** A request that sends a Basic login is served as that login, whatever session comes with it. */
    @Test
    void aBasicLoginOutranksASessionForAnotherLogin() throws Exception {
        String a = signIn(TEAM_A);

        assertThat(send("GET", "/api/login", a, TEAM_B, null, null).body()).isEqualTo("{\"login\":\"team-b\"}");
        assertThat(get("/api/login", a).body()).isEqualTo("{\"login\":\"team-a\"}");
    }
}

/** With no gate password there is no login to show or keep. In this file to sit beside the gate-on cases. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "tsanet.demo.data-dir=${java.io.tmpdir}/tsanet-demo-session-off-test-${random.uuid}"
})
class GateOffLoginTest {

    @LocalServerPort
    private int port;

    private HttpResponse<String> send(String method, String path) throws Exception {
        return HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("X-XSRF-TOKEN", "t").header("Cookie", "XSRF-TOKEN=t")
                .method(method, HttpRequest.BodyPublishers.noBody()).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    /**
     * The demo's own page, not the sign-in page, and its Logout hidden. The page's script shows the
     * button only for the login name {@code /api/login} gives it (app.js), and here that is none.
     */
    @Test
    void thePageOpensWithNoSignInAndItsLogoutStaysHidden() throws Exception {
        HttpResponse<String> page = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).header("Accept", "text/html").build(),
            HttpResponse.BodyHandlers.ofString());

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("<button id=\"logout-btn\" class=\"secondary\" hidden>").doesNotContain("login-form");

        HttpResponse<String> login = send("GET", "/api/login");
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.body()).isEqualTo("{\"login\":null}");
    }

    /** Nobody signs in with the gate off, so the sign-in page, opened by its address, leads to the demo. */
    @Test
    void theSignInPageSendsTheBrowserToTheDemo() throws Exception {
        HttpResponse<String> answer = send("GET", "/login.html");

        assertThat(answer.statusCode()).isEqualTo(302);
        assertThat(answer.headers().firstValue("Location")).contains("/");
    }

    @Test
    void aSignInKeepsNothingAndNothingAnswersLogout() throws Exception {
        HttpResponse<String> signIn = send("POST", "/api/login");
        assertThat(signIn.statusCode()).isEqualTo(204);
        assertThat(signIn.headers().allValues("Set-Cookie")).noneMatch(cookie -> cookie.startsWith("JSESSIONID"));

        assertThat(send("POST", "/logout").statusCode()).isEqualTo(404);
    }
}
