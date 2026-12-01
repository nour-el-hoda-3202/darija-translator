package ma.darija.translator;

import jakarta.security.auth.message.config.AuthConfigFactory;
import ma.darija.translator.rest.TranslatorApplication;
import ma.darija.translator.security.BasicAuthServerAuthModule;
import ma.darija.translator.security.UserStore;
import ma.darija.translator.service.TranslationService;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.authenticator.BasicAuthenticator;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.LoginConfig;
import org.apache.tomcat.util.descriptor.web.SecurityCollection;
import org.apache.tomcat.util.descriptor.web.SecurityConstraint;
import org.glassfish.jersey.servlet.ServletContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Embedded Tomcat 10.1 hosting the Jakarta REST application, secured by a
 * Jakarta Authentication {@link BasicAuthServerAuthModule}.
 */
public class TranslatorServer {

    public static final String API_PREFIX = "/api";
    public static final String PROTECTED_PATTERN = API_PREFIX + "/translator/*";

    private final Tomcat tomcat = new Tomcat();
    private final int requestedPort;

    public TranslatorServer(int port, TranslationService service, UserStore users, String realm) throws IOException {
        this.requestedPort = port;
        Path baseDir = Files.createTempDirectory("darija-tomcat");
        baseDir.toFile().deleteOnExit();
        tomcat.setBaseDir(baseDir.toString());
        tomcat.setPort(port);
        tomcat.getConnector().setURIEncoding("UTF-8");

        Context ctx = tomcat.addContext("", baseDir.toString());

        // 1) Jakarta REST (Jersey) servlet mounted on /api/*
        Tomcat.addServlet(ctx, "jersey", new ServletContainer(new TranslatorApplication(service)))
                .setLoadOnStartup(1);
        ctx.addServletMappingDecoded(API_PREFIX + "/*", "jersey");

        // 2) Declarative security: /api/translator/* requires the translator-user role
        LoginConfig loginConfig = new LoginConfig();
        loginConfig.setAuthMethod("BASIC");
        loginConfig.setRealmName(realm);
        ctx.setLoginConfig(loginConfig);
        ctx.addSecurityRole(UserStore.ROLE_USER);

        SecurityCollection collection = new SecurityCollection("translator-api", "Darija translation endpoint");
        collection.addPatternDecoded(PROTECTED_PATTERN);
        collection.addOmittedMethod("OPTIONS"); // let CORS preflight through
        SecurityConstraint constraint = new SecurityConstraint();
        constraint.addCollection(collection);
        constraint.addAuthRole(UserStore.ROLE_USER);
        constraint.setAuthConstraint(true);
        ctx.addConstraint(constraint);

        // Explicitly leave OPTIONS (CORS preflight) unauthenticated.
        SecurityCollection preflight = new SecurityCollection("cors-preflight", "CORS preflight");
        preflight.addPatternDecoded(PROTECTED_PATTERN);
        preflight.addMethod("OPTIONS");
        SecurityConstraint preflightConstraint = new SecurityConstraint();
        preflightConstraint.addCollection(preflight);
        ctx.addConstraint(preflightConstraint);

        // The authenticator valve delegates to Jakarta Authentication as soon as
        // an AuthConfigProvider is registered for this application context.
        ctx.getPipeline().addValve(new BasicAuthenticator());

        // 3) Jakarta Authentication: register our ServerAuthModule for this web app
        BasicAuthServerAuthModule sam = new BasicAuthServerAuthModule(users, realm);
        ctx.addServletContainerInitializer((classes, servletContext) ->
                AuthConfigFactory.getFactory().registerServerAuthModule(sam, servletContext), null);
    }

    public void start() throws LifecycleException {
        tomcat.start();
    }

    public void await() {
        tomcat.getServer().await();
    }

    public void stop() throws LifecycleException {
        tomcat.stop();
        tomcat.destroy();
    }

    /** Actual port (useful when started with port 0). */
    public int port() {
        int local = tomcat.getConnector().getLocalPort();
        return local > 0 ? local : requestedPort;
    }
}
