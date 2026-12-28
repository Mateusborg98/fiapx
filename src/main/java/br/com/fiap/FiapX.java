package br.com.fiap;

import java.nio.file.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;

@SpringBootApplication
@EnableScheduling
public class FiapX {
    public static void main(String[] args) {
        SpringApplication.run(FiapX.class, args);
    }

    @Bean
    Path storage(@org.springframework.beans.factory.annotation.Value("${storage:data}") String dir) throws Exception {
        return Files.createDirectories(Path.of(dir).toAbsolutePath());
    }

    @Bean
    BCryptPasswordEncoder encoder() { return new BCryptPasswordEncoder(); }

    @Bean
    UserDetailsService users(JdbcTemplate db) {
        return name -> db.query("select password_hash from accounts where username=?",
                (rs,i) -> User.withUsername(name).password(rs.getString(1)).roles("USER").build(), name)
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Conta inválida"));
    }

    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(a -> a.requestMatchers("/", "/index.html", "/csrf", "/register", "/error")
                        .permitAll().anyRequest().authenticated())
                .formLogin(f -> f.successHandler((req,res,user) -> res.setStatus(204))
                        .failureHandler((req,res,e) -> res.setStatus(401)))
                .logout(l -> l.logoutSuccessHandler((req,res,user) -> res.setStatus(204)))
                .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> res.setStatus(401)))
                .build();
    }
}
