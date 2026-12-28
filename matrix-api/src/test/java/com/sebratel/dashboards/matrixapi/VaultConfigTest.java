package com.sebratel.dashboards.matrixapi;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Perfil "vault" contra um Vault de mentira (AppRole + KV v2) no protocolo HTTP dele. */
class VaultConfigTest {

    private static final String SEGREDO = "/v1/secret/data/dashboards/staging";

    /** Contexto vazio: so a configuracao interessa, sem subir bancos nem web. */
    @Configuration
    static class Vazio {
    }

    private final List<String> chamadas = new CopyOnWriteArrayList<>();
    private HttpServer vault;
    private int statusLogin = 200;
    private String segredos = "{\"DB_PASSWORD\":\"senha-do-vault\"}";

    @BeforeEach
    void subirVault() throws IOException {
        vault = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        vault.createContext("/", troca -> {
            String caminho = troca.getRequestURI().getPath();
            chamadas.add(troca.getRequestMethod() + " " + caminho);
            troca.getRequestBody().readAllBytes();
            int status = 200;
            String corpo;
            if (caminho.equals("/v1/auth/approle/login")) {
                status = statusLogin;
                corpo = status == 200
                        ? "{\"auth\":{\"client_token\":\"token\",\"lease_duration\":3600,\"renewable\":true}}"
                        : "{\"errors\":[\"invalid role or secret ID\"]}";
            } else if (caminho.startsWith("/v1/sys/internal/ui/mounts/")) {
                corpo = "{\"data\":{\"path\":\"secret/\",\"type\":\"kv\",\"options\":{\"version\":\"2\"}}}";
            } else if (caminho.equals(SEGREDO) && segredos != null) {
                corpo = "{\"lease_duration\":0,\"data\":{\"data\":" + segredos + ",\"metadata\":{\"version\":1}}}";
            } else {
                status = 404;
                corpo = "{\"errors\":[]}";
            }
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(status, bytes.length);
            troca.getResponseBody().write(bytes);
            troca.close();
        });
        vault.start();
    }

    @AfterEach
    void derrubarVault() {
        vault.stop(0);
    }

    /** Argumentos vencem o application.yml, como as variaveis de ambiente que o compose passa. */
    private ConfigurableApplicationContext subir(String... extras) {
        String[] args = new String[extras.length + 4];
        args[0] = "--spring.profiles.active=vault";
        args[1] = "--VAULT_ADDR=http://127.0.0.1:" + vault.getAddress().getPort();
        args[2] = "--VAULT_ROLE_ID=papel";
        args[3] = "--VAULT_SECRET_ID=segredo";
        System.arraycopy(extras, 0, args, 4, extras.length);
        return new SpringApplicationBuilder(Vazio.class).web(WebApplicationType.NONE).run(args);
    }

    @Test
    @DisplayName("O Vault vence a variavel da stack; sem a chave no Vault vale a variavel")
    void precedencia() {
        try (var contexto = subir("--DB_PASSWORD=", "--DB_USER=do-portainer")) {
            Environment env = contexto.getEnvironment();
            assertThat(env.getProperty("spring.datasource.password")).isEqualTo("senha-do-vault");
            assertThat(env.getProperty("spring.datasource.username")).isEqualTo("do-portainer");
        }
        assertThat(chamadas).contains("POST /v1/auth/approle/login", "GET " + SEGREDO);
    }

    @Test
    @DisplayName("AppRole recusado: o servico nao sobe")
    void appRoleInvalido() {
        statusLogin = 400;
        assertThatThrownBy(this::subir).isNotNull();
    }

    @Test
    @DisplayName("Segredo ainda nao criado no Vault: valem as variaveis da stack")
    void segredoInexistente() {
        segredos = null;
        try (var contexto = subir("--DB_PASSWORD=do-portainer")) {
            assertThat(contexto.getEnvironment().getProperty("spring.datasource.password")).isEqualTo("do-portainer");
        }
        assertThat(chamadas).contains("GET " + SEGREDO);
    }

    @Test
    @DisplayName("Perfil vazio (stack sem VAULT_ROLE_ID): o Vault nao e consultado")
    void semPerfil() {
        try (var contexto = new SpringApplicationBuilder(Vazio.class).web(WebApplicationType.NONE)
                .run("--spring.profiles.active=", "--DB_PASSWORD=do-portainer")) {
            assertThat(contexto.getEnvironment().getProperty("spring.datasource.password")).isEqualTo("do-portainer");
        }
        assertThat(chamadas).isEmpty();
    }
}
