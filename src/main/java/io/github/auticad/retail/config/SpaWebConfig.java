package io.github.auticad.retail.config;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serve l'app React compilata (classpath:/static/app/, copiata lì da Maven nella fase 6) sotto /app/.
 *
 * <p>React Router gestisce gli indirizzi nel browser: /app/shop/esito esiste solo per React, non come file.
 * Se l'utente ricarica la pagina, il server riceve quell'indirizzo e, senza questa configurazione,
 * risponderebbe 404. Qui un indirizzo senza estensione che non corrisponde a un file restituisce
 * index.html, e React mostra la pagina giusta. Un file mancante con estensione (es. /app/assets/x.js)
 * resta un 404: restituire HTML al posto di uno script nasconderebbe l'errore.
 *
 * <p>Thymeleaf (/, /stores, /sales), le API (/api/**) e Swagger non passano di qui.
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {

    static final String LOCATION = "classpath:/static/app/";

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // /app senza barra finale: lo portiamo a /app/, l'indirizzo base con cui Vite compila l'app
        registry.addRedirectViewController("/app", "/app/");
        // /app/ è una cartella: il gestore dei file statici non la serve da solo, la giriamo a index.html
        registry.addViewController("/app/").setViewName("forward:/app/index.html");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // I file in assets/ hanno l'impronta del contenuto nel nome (index-3f9a1c.js): un nuovo build crea
        // nomi nuovi, quindi il browser può tenerli in cache per un anno senza rischi.
        registry.addResourceHandler("/app/assets/**")
                .addResourceLocations(LOCATION + "assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic());

        // Tutto il resto, index.html compreso: il browser deve ricontrollare a ogni visita, altrimenti
        // dopo un aggiornamento continuerebbe a chiedere i vecchi file di assets/.
        registry.addResourceHandler("/app/**")
                .addResourceLocations(LOCATION)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true)
                .addResolver(new SpaResourceResolver());
    }

    /** Restituisce il file richiesto se esiste, altrimenti index.html per gli indirizzi di React Router. */
    static class SpaResourceResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            if (!resourcePath.isEmpty() && !resourcePath.endsWith("/")) {
                Resource file = super.getResource(resourcePath, location);
                if (file != null) {
                    return file;
                }
                String lastSegment = resourcePath.substring(resourcePath.lastIndexOf('/') + 1);
                if (lastSegment.contains(".")) {
                    return null; // file vero e proprio che non esiste: 404
                }
            }
            return super.getResource("index.html", location);
        }
    }
}
