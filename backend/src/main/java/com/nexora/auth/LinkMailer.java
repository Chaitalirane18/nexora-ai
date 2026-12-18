package com.nexora.auth;

import com.nexora.common.AppProps;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Sends account links by SMTP when spring.mail.host is configured; otherwise logs them in development. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LinkMailer {
    private final ObjectProvider<JavaMailSender> sender;
    private final AppProps props;
    @Value("${nexora.mail-from:no-reply@nexora.local}")
    private String from;

    public void send(String to, String subject, String path) {
        String link = props.appUrl() + path;
        JavaMailSender s = sender.getIfAvailable();
        if (s != null) {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(from);
            m.setTo(to);
            m.setSubject(subject);
            m.setText(link);
            try {
                s.send(m);
            } catch (RuntimeException e) {
                log.error("Failed to send '{}' email: {}", subject, e.getMessage());
            }
        } else if (props.logLinks()) {
            log.info("[dev mail] {} -> {}", subject, link);
        } else {
            log.warn("No SMTP server configured; '{}' email was not delivered", subject);
        }
    }
}
