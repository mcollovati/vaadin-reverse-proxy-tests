package com.vaadin.reverseproxy.it;

import java.util.List;

import com.microsoft.playwright.options.Cookie;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What the backend writes into a response has to carry the public URL prefix,
 * not the backend's own context path.
 * <p>
 * Every proxy tree gets there by a different route. Apache, NGINX, HAProxy and
 * Caddy rewrite {@code Location} and {@code Set-Cookie} on the way out. Traefik
 * cannot, so its scenarios send {@code X-Forwarded-Prefix} on the way in and
 * have Spring rebuild the context path from it. This test asserts the outcome
 * and not the mechanism, so it holds for both.
 * <p>
 * The forwarded-prefix route can break silently: Spring Boot 4.2 started
 * ignoring {@code X-Forwarded-Prefix} unless
 * {@code server.request.header.forwarded.use-prefix} is set, and nothing failed
 * except an indirect symptom in {@link HelloHillaIT}, in three scenarios out of
 * five affected (weekly sweep 46847159284).
 */
class PublicPrefixIT extends BaseIT {

    /**
     * {@code /test-redirect} answers with a redirect the backend builds from
     * its own context path. Through the proxy it must land on the public URL.
     * <p>
     * Skipped where losing the prefix is the scenario's point, which the CI
     * runner signals with {@code -Dit.redirect.keeps.prefix=false}: the Traefik
     * {@code custom-to-root-context} rows that do not forward the prefix.
     */
    @Test
    void redirectKeepsThePublicPrefix() {
        assumeTrue(Boolean.parseBoolean(
                System.getProperty("it.redirect.keeps.prefix", "true")),
                "this scenario loses the prefix in a redirect on purpose");

        navigate("test-redirect");

        assertEquals(baseUrl() + "hello-flow", page.url(),
                "the redirect left the public URL: the Location header "
                        + "carries the backend's context path, not the "
                        + "proxy's prefix");
        assertThat(page.getByText("Say hello in many languages")).isVisible();
    }

    /**
     * Hilla's {@code csrfToken} cookie gets the backend's context path as its
     * {@code Path}. If the proxy does not correct that, the browser never sends
     * the cookie back, and every Hilla endpoint call fails with 401.
     */
    @Test
    void csrfCookieIsScopedToThePublicUrl() {
        navigate("");

        List<Cookie> csrf = context.cookies(baseUrl()).stream()
                .filter(c -> c.name.equals("csrfToken")).toList();
        List<String> allPaths = context.cookies().stream()
                .filter(c -> c.name.equals("csrfToken"))
                .map(c -> c.path).toList();
        assertFalse(csrf.isEmpty(),
                "no csrfToken cookie applies to " + baseUrl()
                        + "; the browser holds it on " + allPaths
                        + " (the backend's context path leaked into "
                        + "Set-Cookie)");
    }
}
