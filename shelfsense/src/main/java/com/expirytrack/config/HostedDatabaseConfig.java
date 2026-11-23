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
@Configuration
public class HostedDatabaseConfig {

    @Bean
    @ConditionalOnExpression("!'${DATABASE_URL:}'.isEmpty()")
    public DataSource hostedDataSource(@Value("${DATABASE_URL}") String address) {
        try {
            URI uri = new URI(address.trim());
            String[] login = uri.getUserInfo().split(":", 2);
            int port = uri.getPort() == -1 ? 5432 : uri.getPort();
            String query = uri.getQuery();
            if (query == null && uri.getHost().contains(".")) {
                query = "sslmode=require";            // an outside address of a database needs SSL
            }
            HikariDataSource ds = new HikariDataSource();
            ds.setJdbcUrl("jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath()
                    + (query == null ? "" : "?" + query));
            ds.setUsername(login[0]);
            ds.setPassword(login.length > 1 ? login[1] : "");
            ds.setMaximumPoolSize(5);                 // the free database is small
            return ds;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "DATABASE_URL must look like postgresql://user:password@host:5432/dbname", e);
        }
    }
}
