package com.harding.hestia.config.security;

import com.harding.hestia.repository.AppUserRepository;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import com.harding.hestia.config.LiveConnectionConfig;
import com.harding.hestia.config.McpServerConfig;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.agent.AgentTokenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;

import static org.springframework.security.config.Customizer.withDefaults;

@Configuration
@EnableWebSecurity
public class WebSecurityConfig {

    @Autowired
    GoogleAuthenticationProvider authenticationProvider;

    @Autowired
    JwtAuthenticationConverter jwtAuthenticationConverter;

    /**
     * Security filter chain for public endpoints (no authentication required).
     * Highest priority (@Order(1)) - handles login, refresh, etc.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain publicSecurityFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher(
                "/auth/login",
                "/auth/login/authcode",
                "/auth/refresh",
                // Dev-only session login; the controller only exists under the
                // 'localdev' profile, so this path 404s everywhere else
                "/auth/dev-login",
                "/units",
                // Microsoft sends the browser here. It only passes the code on to the signed-in app.
                "/mail/outlook/callback",
                // Who sent an invite: the invited person sees it before they sign in. To accept it, they sign in.
                "/invites/*",
                // The member's live connection to a web job. Its one-time ticket is the permission.
                LiveConnectionConfig.MEMBER_PATH,
                // How an agent connects itself. The keys need a pairing code, which a member made.
                "/agent-setup",
                "/agent-setup/keys",
                "/error",
                "/actuator/health/**"
            )
            .cors(withDefaults())
            .authorizeHttpRequests(authorize -> authorize
                .anyRequest().permitAll()
            )
            .csrf(AbstractHttpConfigurer::disable);

        return http.build();
    }

    /**
     * Security filter chain for the MCP endpoint, used by the household agent only.
     * The agent signs in with a static agent token, never a session or a member JWT.
     * Each MCP server lets in only its own token class: the main token on /mcp, the reader token on /mcp/reader.
     * The agent API (/agent/**) is for the main token: the OpenClaw plugin reads Hestia's guides and sends car
     * pictures there, because MCP cannot carry a file.
     */
    private static final String AGENT_API = "/agent/**";
    /** The runner has the least: its token opens only its web jobs, and no other token opens those. */
    private static final String RUNNER_API = "/runner/**";

    @Bean
    @Order(2)
    public SecurityFilterChain agentSecurityFilterChain(HttpSecurity http, AgentTokenService agentTokenService) throws Exception {
        http
            .securityMatcher(McpServerConfig.MAIN_PATH, McpServerConfig.READER_PATH, AGENT_API, RUNNER_API)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new AgentTokenAuthenticationFilter(agentTokenService), AnonymousAuthenticationFilter.class)
            .authorizeHttpRequests(authorize -> authorize
                .requestMatchers(McpServerConfig.READER_PATH).hasAuthority(AgentAuthentication.authorityOf(AgentTokenClass.READER))
                .requestMatchers(RUNNER_API).hasAuthority(AgentAuthentication.authorityOf(AgentTokenClass.RUNNER))
                .anyRequest().hasAuthority(AgentAuthentication.authorityOf(AgentTokenClass.MAIN))
            )
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            )
            .csrf(AbstractHttpConfigurer::disable);

        return http.build();
    }

    /**
     * Security filter chain for session-authenticated requests (web + mobile hybrid).
     * Lowest priority (@Order(3)) - handles all other requests.
     *
     * This filter chain supports:
     * - Web clients: Session-based authentication with cookies
     * - Mobile clients: JWT tokens via Bearer header (oauth2ResourceServer)
     */
    @Bean
    @Order(3)
    public SecurityFilterChain sessionSecurityFilterChain(HttpSecurity http, AppUserRepository members) throws Exception {
        http
            .cors(withDefaults())
            .logout(logout -> logout.logoutUrl("/auth/logout"))
            .addFilterBefore(new SessionMemberFilter(members), BearerTokenAuthenticationFilter.class)
            .authorizeHttpRequests(authorize -> authorize
                // Health is public in the first chain. The rest (env, heapdump, ...) shows secrets and
                // decrypted tokens, and any Google account can sign in.
                .requestMatchers("/actuator/**").denyAll()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
            )
            .csrf(AbstractHttpConfigurer::disable)
            .securityContext(securityContext ->
                securityContext.requireExplicitSave(true));

        return http.build();
    }

    @Bean
    AuthenticationManager authenticationManager(HttpSecurity http) throws Exception {
        AuthenticationManagerBuilder authenticationManagerBuilder =
                http.getSharedObject(AuthenticationManagerBuilder.class);

        authenticationManagerBuilder.authenticationProvider(authenticationProvider);

        return authenticationManagerBuilder.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.asList(
                "http://localhost:5173",
                "http://192.168.1.159:5173",
                "http://localhost:5174",
                "http://192.168.1.159:5174",
                // Expo web dev server (the Hestia app on the web)
                "http://localhost:8081",
                "http://grubplanner.co.uk",
                "https://grubplanner.co.uk"
        ));
        configuration.setAllowedMethods(Arrays.asList(
            "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
        ));
        configuration.setAllowedHeaders(Arrays.asList(
            "Authorization", "Content-Type", "X-Client-Type"
        ));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

}
