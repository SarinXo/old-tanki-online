/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.services.hibernate;

import gtanks.logger.Logger;
import gtanks.utils.ResourceUtils;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.h2.tools.RunScript;

public class HibernateService {
    private static final String HIBERNATE_CLASSPATH_CONFIG = "config/hibernate.cfg.xml";
    private static final String H2_URL_PREFIX = "jdbc:h2:";
    private static final String H2_SCHEMA_SCRIPT = "h2-init.sql";
    private static SessionFactory sessionFactory = HibernateService.createSessionFactory();

    private static SessionFactory createSessionFactory() {
        try {
            Configuration configuration = new Configuration().configure(HIBERNATE_CLASSPATH_CONFIG);
            applyH2Schema(configuration);
            return configuration.buildSessionFactory();
        } catch (Exception ignored) {
            Configuration configuration = new Configuration().configure(new File(ResourceUtils.config("hibernate.cfg.xml")));
            applyH2Schema(configuration);
            return configuration.buildSessionFactory();
        }
    }

    // Для файловой H2 один раз применяем схему (h2-init.sql, идемпотентно) до поднятия фабрики.
    private static void applyH2Schema(Configuration configuration) {
        String url = configuration.getProperty("hibernate.connection.url");
        if (url == null || !url.startsWith(H2_URL_PREFIX)) {
            return;
        }
        String scriptPath = ResourceUtils.db(H2_SCHEMA_SCRIPT);
        if (!new File(scriptPath).exists()) {
            Logger.log("H2 schema script not found: " + scriptPath);
            return;
        }
        try {
            RunScript.execute(url,
                    configuration.getProperty("hibernate.connection.username"),
                    configuration.getProperty("hibernate.connection.password"),
                    scriptPath,
                    StandardCharsets.UTF_8,
                    true);
            Logger.log("H2 schema applied from " + scriptPath);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static SessionFactory getSessionFactory() {
        return sessionFactory;
    }
}
