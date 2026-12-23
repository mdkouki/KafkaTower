package com.lynra.kafkatower;

import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.Filter;

/** MockMvc through the real security filter chains, signed in by putting a user into the session. */
final class OwnershipMockMvc {

    /** Generated per run so no credential is committed. */
    static final String API_TOKEN = java.util.UUID.randomUUID().toString().replace("-", "");

    private OwnershipMockMvc() {
    }

    static MockMvc through(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    static MockHttpSession sessionOf(String username, String... roles) {
        var principal = User.withUsername(username).password("x").roles(roles).build();
        SecurityContext security = new SecurityContextImpl(new UsernamePasswordAuthenticationToken(
                principal, "x", AuthorityUtils.createAuthorityList(java.util.Arrays.stream(roles).map(r -> "ROLE_" + r).toArray(String[]::new))));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }
}
