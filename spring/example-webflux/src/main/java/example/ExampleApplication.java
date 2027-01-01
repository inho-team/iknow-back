package example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import run.iknow.back.web.ApiException;
import run.iknow.back.webflux.ProblemSecurityHandler;

@SpringBootApplication
public class ExampleApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExampleApplication.class, args);
    }

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http, ProblemSecurityHandler problems) {
        return http.csrf(csrf -> csrf.accessDeniedHandler(problems))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .authorizeExchange(exchanges ->
                        exchanges.pathMatchers("/notes/**").permitAll().anyExchange().authenticated())
                .build();
    }

    @RestController
    static class NoteController {
        @GetMapping("/notes/1")
        Mono<String> note() {
            return Mono.error(new ApiException(404, "NOTE_NOT_FOUND", "메모를 찾을 수 없습니다."));
        }
    }
}
