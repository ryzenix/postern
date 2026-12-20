package io.github.ryzenix.postern.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class RequestIdFilterTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PingController())
            .addFilters(new RequestIdFilter())
            .build();

    @Test
    void generatesAnIdWhenTheClientSendsNone() throws Exception {
        String id = mvc.perform(get("/v1/ping")).andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(id).hasSize(36); // a UUID
    }

    @Test
    void echoesAValidIncomingId() throws Exception {
        String id = mvc.perform(get("/v1/ping").header("X-Request-Id", "abc-123"))
                .andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(id).isEqualTo("abc-123");
    }

    @Test
    void replacesAnInvalidIncomingId() throws Exception {
        String id = mvc.perform(get("/v1/ping").header("X-Request-Id", "bad id!"))
                .andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(id).isNotEqualTo("bad id!").hasSize(36);
    }

    @Test
    void clearsTheLoggingContextAfterTheRequest() throws Exception {
        mvc.perform(get("/v1/ping").header("X-Request-Id", "abc-123"));
        assertThat(MDC.get("requestId")).isNull();
    }
}