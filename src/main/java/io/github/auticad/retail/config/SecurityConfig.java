package io.github.auticad.retail.config;

import static io.github.auticad.retail.security.Roles.ADMIN;
import static io.github.auticad.retail.security.Roles.DAILY_SUMMARY_READERS;
import static io.github.auticad.retail.security.Roles.IMPORTERS;
import static io.github.auticad.retail.security.Roles.IMPORT_READERS;
import static io.github.auticad.retail.security.Roles.KPI_READERS;
import static io.github.auticad.retail.security.Roles.MANAGER;
import static io.github.auticad.retail.security.Roles.RAW_DATA_READERS;
import static io.github.auticad.retail.security.Roles.STORE_STAFF;
import static io.github.auticad.retail.security.Roles.STORE_STAFF_OR_SYSTEM;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.access.RequestMatcherDelegatingAccessDeniedHandler;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.util.matcher.RequestMatcher;

import io.github.auticad.retail.security.ApiKeyAuthenticationFilter;
import io.github.auticad.retail.security.ProblemResponses;
import io.github.auticad.retail.security.Roles;
import io.github.auticad.retail.security.SafeRedirectSuccessHandler;
import io.github.auticad.retail.security.SecurityProperties;

/**
 * Fase 7: chi può fare cosa.
 *
 * <ul>
 *   <li>Persone (admin, manager, cassa): login con modulo, sessione e protezione CSRF. React e API stanno
 *       sulla stessa origine, quindi il cookie di sessione basta e il token CSRF viaggia in un cookie
 *       leggibile da JavaScript (XSRF-TOKEN) e torna nell'intestazione X-XSRF-TOKEN.</li>
 *   <li>Sistemi (Power BI, n8n, demo): chiave tecnica, vedi {@link ApiKeyAuthenticationFilter}.</li>
 *   <li>Pubblico: catalogo, negozio online, eventi del funnel, notifica di pagamento (protetta dalla firma HMAC).</li>
 * </ul>
 * Le regole si leggono dall'alto in basso: vale la prima che corrisponde alla richiesta.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /** Richieste alle API: rispondono 401/403 in JSON invece di portare alla pagina di login. */
    static final RequestMatcher API = request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProperties properties) throws Exception {
        ApiKeyAuthenticationFilter apiKeys = new ApiKeyAuthenticationFilter(validApiKeys(properties));

        // Dopo il login si torna solo a pagine vere, mai a una chiamata API
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setRequestMatcher(request -> !API.matches(request) && "GET".equals(request.getMethod()));

        http
            .authorizeHttpRequests(auth -> auth
                // --- pubblico: login, errori, file statici, app React (le sue API sono protette a parte)
                .requestMatchers("/login", "/error", "/css/**", "/webjars/**", "/favicon.ico").permitAll()
                .requestMatchers("/app", "/app/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                // --- pubblico: catalogo e negozio online
                .requestMatchers(HttpMethod.GET, "/api/v1/products", "/api/v1/products/**", "/api/v1/categories").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/me").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/shop/checkouts").permitAll() // canale STORE: controllo nel controller
                .requestMatchers(HttpMethod.GET, "/api/v1/shop/checkouts/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/shop/provinces").permitAll() // patch 7.1: menu delle province
                .requestMatchers(HttpMethod.POST, "/api/v1/events").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/payments/notify").permitAll() // firma HMAC verificata dal servizio
                // --- KPI e dashboard: MANAGER, ADMIN, sistemi in lettura
                .requestMatchers(HttpMethod.GET, "/api/v1/kpi/**").hasAnyRole(KPI_READERS)
                // --- fase 12-bis: proposte di riassortimento e di sconto, in sola lettura, come i KPI
                .requestMatchers(HttpMethod.GET, "/api/v1/assortimento/**").hasAnyRole(KPI_READERS)
                .requestMatchers(HttpMethod.GET, "/").hasAnyRole(MANAGER, ADMIN)
                // --- fase 11: assistente KPI. Domande solo MANAGER (chiamate a pagamento), commento del giorno
                //     anche per n8n con la chiave di lettura. ADMIN escluso dalle domande, come da piano.
                .requestMatchers(HttpMethod.POST, "/api/v1/assistant/ask").hasRole(MANAGER)
                .requestMatchers(HttpMethod.GET, "/api/v1/assistant/daily-summary").hasAnyRole(DAILY_SUMMARY_READERS)
                // --- fase 11-ter: dati grezzi in sola lettura; mascheramento dei dati personali nel servizio
                .requestMatchers(HttpMethod.GET, "/api/v1/raw/**").hasAnyRole(RAW_DATA_READERS)
                // --- anagrafica negozi: lettura per il personale e i sistemi, modifiche solo ADMIN
                .requestMatchers(HttpMethod.GET, "/api/v1/stores", "/api/v1/stores/*", "/api/v1/districts")
                    .hasAnyRole(STORE_STAFF_OR_SYSTEM)
                .requestMatchers("/api/v1/stores", "/api/v1/stores/**").hasRole(ADMIN)
                .requestMatchers("/stores", "/stores/**").hasRole(ADMIN)
                // --- vendite in negozio
                .requestMatchers("/api/v1/sales", "/api/v1/sales/**").hasAnyRole(STORE_STAFF)
                .requestMatchers("/sales", "/sales/**").hasAnyRole(STORE_STAFF)
                // --- fase 8: import dei file dei negozi. Scrivono ADMIN e n8n, consulta anche il MANAGER
                .requestMatchers(HttpMethod.GET, "/api/v1/imports", "/api/v1/imports/**").hasAnyRole(IMPORT_READERS)
                .requestMatchers(HttpMethod.POST, "/api/v1/imports", "/api/v1/imports/**").hasAnyRole(IMPORTERS)
                // --- fase 13: calcolo delle previsioni (le letture sono sotto /api/v1/kpi)
                .requestMatchers(HttpMethod.POST, "/api/v1/forecast/**").hasAnyRole(IMPORTERS)
                // --- documentazione delle API e monitoraggio
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                    .hasAnyRole(MANAGER, ADMIN)
                .requestMatchers("/actuator/**").hasRole(ADMIN)
                // --- tutto il resto: almeno un accesso
                .anyRequest().authenticated())
            .addFilterBefore(apiKeys, UsernamePasswordAuthenticationFilter.class)
            .formLogin(form -> form
                .loginPage("/login")
                .successHandler(new SafeRedirectSuccessHandler())
                .permitAll())
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout")
                .permitAll())
            .requestCache(cache -> cache.requestCache(requestCache))
            .exceptionHandling(errors -> errors
                .defaultAuthenticationEntryPointFor(ProblemResponses.unauthorized(), API)
                // Tutto il resto (pagine Thymeleaf) va al login, qualunque sia l'intestazione Accept
                .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login"),
                        request -> !API.matches(request))
                // Gestore esplicito e non "default...For": il filtro CSRF usa solo quello impostato così,
                // e anche un token CSRF mancante deve rispondere in JSON sulle API
                .accessDeniedHandler(accessDenied()))
            .csrf(csrf -> {
                // Cookie XSRF-TOKEN leggibile da JavaScript e intestazione X-XSRF-TOKEN, come richiede una SPA
                csrf.spa();
                // Nessun cookie di sessione in gioco: la notifica è firmata, le chiavi tecniche non usano il browser
                csrf.ignoringRequestMatchers(
                        request -> "/api/v1/payments/notify".equals(request.getRequestURI()),
                        ApiKeyAuthenticationFilter::carriesApiKey);
            });
        return http.build();
    }

    /** API: 403 in problem+json; pagine Thymeleaf: pagina di errore standard (error.html). */
    private static AccessDeniedHandler accessDenied() {
        LinkedHashMap<RequestMatcher, AccessDeniedHandler> handlers = new LinkedHashMap<>();
        handlers.put(API, ProblemResponses.forbidden());
        return new RequestMatcherDelegatingAccessDeniedHandler(handlers, new AccessDeniedHandlerImpl());
    }

    /** Le password in chiaro vengono codificate con bcrypt all'avvio; quelle già codificate ({bcrypt}...) restano. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(SecurityProperties properties, PasswordEncoder encoder) {
        List<UserDetails> users = new ArrayList<>();
        Roles.USERS.forEach((username, role) -> {
            String password = properties.users().get(username);
            if (password == null || password.isBlank() || isPlaceholder(password)) {
                log.warn("Utente '{}' non attivo: manca retail.security.users.{} in config/local-secrets.properties "
                        + "(o la variabile RETAIL_SECURITY_USERS_{})", username, username, username.toUpperCase());
                return;
            }
            String encoded = password.startsWith("{") ? password : encoder.encode(password);
            users.add(User.withUsername(username).password(encoded).roles(role).build());
        });
        properties.users().keySet().stream()
                .filter(name -> !Roles.USERS.containsKey(name))
                .forEach(name -> log.warn("Utente '{}' ignorato: gli utenti previsti sono {}", name, Roles.USERS.keySet()));
        log.info("Utenti attivi: {}", users.stream().map(UserDetails::getUsername).sorted().toList());
        return new InMemoryUserDetailsManager(users);
    }

    private static Map<String, String> validApiKeys(SecurityProperties properties) {
        Map<String, String> valid = new HashMap<>();
        properties.apiKeys().forEach((system, key) -> {
            if (!Roles.API_KEYS.containsKey(system)) {
                log.warn("Chiave tecnica '{}' ignorata: i sistemi previsti sono {}", system, Roles.API_KEYS.keySet());
            } else if (key == null || key.length() < 32 || isPlaceholder(key)) {
                log.warn("Chiave tecnica '{}' ignorata: servono almeno 32 caratteri", system);
            } else {
                valid.put(system, key);
            }
        });
        log.info("Chiavi tecniche attive: {}", valid.keySet().stream().sorted().toList());
        return valid;
    }

    /** Valori del modello rimasti come "<password-admin>": meglio nessun utente che una password nota. */
    private static boolean isPlaceholder(String value) {
        return value.startsWith("<") && value.endsWith(">");
    }

}
