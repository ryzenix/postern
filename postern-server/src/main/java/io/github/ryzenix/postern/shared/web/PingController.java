package io.github.ryzenix.postern.shared.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1")
public class PingController {

    private static final Logger log = LoggerFactory.getLogger(PingController.class);

    public record PingResponse(String status) {}

    @GetMapping("/ping")
    public PingResponse ping() {
        log.info("Ping received");
        return new PingResponse("ok");
    }
}