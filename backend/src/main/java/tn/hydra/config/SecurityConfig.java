package tn.hydra.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.ShallowEtagHeaderFilter;
import tn.hydra.modules.ModuleDoor;
import tn.hydra.modules.Modules;
import tn.hydra.auth.phone.PhoneTokenFilter;
import tn.hydra.auth.phone.PhoneTokens;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.security.PasswordChangeRequiredFilter;
import tn.hydra.subaccess.SubPerson;
import tn.hydra.subaccess.SubTokenFilter;
import tn.hydra.subaccess.SubTokens;
import tn.hydra.tenant.TenantContextFilter;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final CorsConfigurationSource corsConfigurationSource;
    private final PasswordChangeRequiredFilter passwordChangeRequiredFilter;

    public SecurityConfig(CorsConfigurationSource corsConfigurationSource,
                          PasswordChangeRequiredFilter passwordChangeRequiredFilter) {
        this.corsConfigurationSource = corsConfigurationSource;
        this.passwordChangeRequiredFilter = passwordChangeRequiredFilter;
    }

    /**
     * T128 (D255): the phone app. No session and no cookie: each call carries the token of the phone, which a page of
     * another site cannot add. So only a call with that token, and the sign-in, are free of the CSRF token.
     * The office pages never open with that token, and a session of the office never opens these addresses.
     */
    @Bean
    @Order(1)
    SecurityFilterChain phoneChain(HttpSecurity http, JdbcTemplate jdbc, PhoneTokens phones, Modules modules) throws Exception {
        http
            .securityMatcher("/api/mobile/**")
            .csrf(csrf -> csrf.ignoringRequestMatchers(PhoneTokenFilter::hasToken).ignoringRequestMatchers("/api/mobile/sign-in"))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/mobile/sign-in").permitAll()
                    .anyRequest().authenticated())
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .exceptionHandling(e -> e.authenticationEntryPoint(
                    (request, response, ex) -> response.sendError(HttpServletResponse.SC_UNAUTHORIZED)));
        http.addFilterBefore(new PhoneTokenFilter(phones), BasicAuthenticationFilter.class);
        // Opening the app costs a few bytes when nothing changed (304). Weak, or the server would no longer compress.
        ShallowEtagHeaderFilter unchanged = new ShallowEtagHeaderFilter();
        unchanged.setWriteWeakETag(true);
        http.addFilterBefore(unchanged, PhoneTokenFilter.class);
        http.addFilterAfter(new TenantContextFilter(jdbc), BasicAuthenticationFilter.class);
        http.addFilterAfter(new ModuleDoor(modules), TenantContextFilter.class);
        return http.build();
    }

    /**
     * T381: the phone of a subcontractor, who is not a person of the company. His token opens this chain only, and nothing else opens it: no cookie, no phone of the company.
     * So a new page of the office is closed to him without thinking of it.
     */
    @Bean
    @Order(2)
    SecurityFilterChain subChain(HttpSecurity http, SubTokens subs, Modules modules) throws Exception {
        http
            .securityMatcher("/api/sub/**")
            .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                    .ignoringRequestMatchers(SubTokenFilter::hasToken).ignoringRequestMatchers("/api/sub/sign-in"))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/sub/sign-in").permitAll()
                    .anyRequest().hasAuthority(SubPerson.AUTHORITY))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .exceptionHandling(e -> e.authenticationEntryPoint(
                    (request, response, ex) -> response.sendError(HttpServletResponse.SC_UNAUTHORIZED)));
        http.addFilterBefore(new SubTokenFilter(subs), BasicAuthenticationFilter.class);
        ShallowEtagHeaderFilter unchanged = new ShallowEtagHeaderFilter();
        unchanged.setWriteWeakETag(true);
        http.addFilterBefore(unchanged, SubTokenFilter.class);
        http.addFilterAfter(new ModuleDoor(modules), BasicAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JdbcTemplate jdbc, Modules modules) throws Exception {
        http
            .csrf(csrf -> csrf
                    .csrfTokenRepository(
                            CookieCsrfTokenRepository.withHttpOnlyFalse())
                    // Plain handler: client sends the raw cookie value as X-XSRF-TOKEN
                    // (the Angular/HttpClient default). The Security 7 default Xor handler
                    // expects a masked 2x-token-length payload and rejects raw cookies.
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                    // U2: public password-reset POSTs happen before the user has a session/CSRF cookie
                    .ignoringRequestMatchers("/api/auth/forgot-password", "/api/auth/reset-password"))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/api/auth/login").permitAll()
                    .requestMatchers("/api/auth/login/code").permitAll()
                    .requestMatchers("/api/auth/password-policy").permitAll()
                    .requestMatchers("/api/auth/mail-status").permitAll()
                    .requestMatchers("/api/auth/forgot-password").permitAll()
                    .requestMatchers("/api/auth/reset-password").permitAll()
                    .requestMatchers("/api/auth/reset-password/check").permitAll()
                    .requestMatchers("/api/support/sign-in").permitAll()
                    .requestMatchers("/error").permitAll()
                    .requestMatchers("/health").permitAll()
                    .anyRequest().authenticated())
            // Allowed origins from HYDRA_ALLOWED_ORIGINS (CorsConfig.corsConfigurationSource).
            .cors(cors -> cors.configurationSource(corsConfigurationSource))
            // Security headers: nosniff, no framing, referrer limited to the origin cross-site.
            .headers(h -> h
                    .contentTypeOptions(Customizer.withDefaults())
                    .frameOptions(f -> f.deny())
                    .referrerPolicy(r -> r.policy(
                            ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .exceptionHandling(e -> e.authenticationEntryPoint(
                    (request, response, ex) -> response.sendError(HttpServletResponse.SC_UNAUTHORIZED)));
        http.addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class);
        // T16: 12 hours after the login the session ends, whatever the activity
        http.addFilterBefore(new tn.hydra.security.SessionRules(), BasicAuthenticationFilter.class);
        // U1: force password change at first login (after authentication, before controllers)
        http.addFilterAfter(passwordChangeRequiredFilter, BasicAuthenticationFilter.class);
        // Core 1a: org + user of the authenticated user on every DB connection of the request
        http.addFilterAfter(new TenantContextFilter(jdbc), BasicAuthenticationFilter.class);
        http.addFilterAfter(new ModuleDoor(modules), TenantContextFilter.class);
        return http.build();
    }

    @Bean
    AuthenticationManager authenticationManager(HydraUserDetailsService uds, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(uds);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}