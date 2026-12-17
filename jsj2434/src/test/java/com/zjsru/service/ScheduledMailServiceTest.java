package com.zjsru.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class ScheduledMailServiceTest {

    @Test
    void sendsMailWithDefaultsWhenFromAndToConfigured() {
        SendEmailService sendEmailService = mock(SendEmailService.class);
        ScheduledMailService service = new ScheduledMailService(
                sendEmailService, "to@example.com", "", "", "from@example.com");

        service.sendScheduledEmail();

        verify(sendEmailService).sendSimpleEmail(
                "to@example.com", ScheduledMailService.DEFAULT_SUBJECT, ScheduledMailService.DEFAULT_TEXT);
    }

    @Test
    void skipsWhenRecipientMissing() {
        SendEmailService sendEmailService = mock(SendEmailService.class);
        ScheduledMailService service = new ScheduledMailService(
                sendEmailService, " ", "subject", "text", "from@example.com");

        service.sendScheduledEmail();

        verifyNoInteractions(sendEmailService);
    }

    @Test
    void skipsWhenSenderMissing() {
        SendEmailService sendEmailService = mock(SendEmailService.class);
        ScheduledMailService service = new ScheduledMailService(
                sendEmailService, "to@example.com", "subject", "text", "");

        service.sendScheduledEmail();

        verifyNoInteractions(sendEmailService);
    }

    @Test
    void doesNotPropagateSendFailure() {
        SendEmailService sendEmailService = mock(SendEmailService.class);
        doThrow(new RuntimeException("smtp down"))
                .when(sendEmailService).sendSimpleEmail(anyString(), anyString(), anyString());
        ScheduledMailService service = new ScheduledMailService(
                sendEmailService, "to@example.com", "subject", "text", "from@example.com");

        assertDoesNotThrow(service::sendScheduledEmail);
    }
}
