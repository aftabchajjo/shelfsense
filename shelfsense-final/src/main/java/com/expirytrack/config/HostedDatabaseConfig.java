package com.expirytrack.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.net.URI;

// Hosts such as Render give the database as ONE address: postgresql://user:password@host:5432/dbname
// When the environment variable DATABASE_URL is set, the app uses that database.
// When it is not set (your own computer), the app keeps using the local H2 file in the data folder.
//
// Two forms are accepted:
//   1. postgresql://user:password@host/dbname           (the Internal Database URL from Render)
//   2. jdbc:postgresql://host:5432/dbname               (then also set DB_USER and DB_PASS)
@Configuration
public class HostedDatabaseConfig {

    @Bean
    @ConditionalOnExpression("!'${DATABASE_URL:}'.isEmpty()")
    public DataSource hostedDataSource(@Value("${DATABASE_URL}") String address,
                                       @Value("${DB_USER:}") String envUser,
                                       @Value("${DB_PASS:}") String envPass) {
        String raw = address.trim();
        String user = envUser;
        String pass = envPass;
        String jdbc;
        try {
            if (raw.startsWith("jdbc:")) {
                jdbc = raw.replaceFirst("^jdbc:postgres://", "jdbc:postgresql://");
                URI u = new URI(jdbc.substring(5));
                if (u.getHost() == null) throw new IllegalArgumentException("no host");
                if (u.getQuery() == null && u.getHost().contains(".")) jdbc += "?sslmode=require";
            } else {
                URI uri = new URI(raw);
                if (uri.getHost() == null) throw new IllegalArgumentException("no host");
                if (uri.getUserInfo() != null) {
                    String[] login = uri.getUserInfo().split(":", 2);
                    user = login[0];
                    pass = login.length > 1 ? login[1] : "";
                }
                int port = uri.getPort() == -1 ? 5432 : uri.getPort();
                String query = uri.getQuery();
                if (query == null && uri.getHost().contains(".")) {
                    query = "sslmode=require";            // an outside address of a database needs SSL
                }
                jdbc = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath()
                        + (query == null ? "" : "?" + query);
            }
        } catch (Exception e) {
            throw new IllegalStateException(problem(raw), e);
        }
        if (user.isEmpty()) {
            throw new IllegalStateException("The database user name is missing. Paste the whole Internal "
                    + "Database URL (it contains user:password@), or also set DB_USER and DB_PASS.");
        }
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(jdbc);
        ds.setUsername(user);
        ds.setPassword(pass);
        ds.setMaximumPoolSize(5);                          // the free database is small
        return ds;
    }

    // Shows only the first characters of the value, never the password
    private static String problem(String raw) {
        String start = raw.length() > 14 ? raw.substring(0, 14) + "..." : raw;
        return "DATABASE_URL is not usable. It starts with \"" + start + "\". Copy the whole Internal Database "
                + "URL from Render. It must start with postgresql:// and contain user:password@host/dbname.";
    }
}
