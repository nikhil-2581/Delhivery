package com.cryptic.controller;

import com.cryptic.model.NotificationLog;
import com.cryptic.repo.NotificationLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Web slice: the controller with a mocked Mongo repository, no database needed. */
@WebMvcTest(NotificationController.class)
class NotificationControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean NotificationLogRepository logRepository;

    private static NotificationLog withId(NotificationLog log, String id) {
        ReflectionTestUtils.setField(log, "id", id);
        return log;
    }

    @Test
    void send_storesLogAndReturnsSent() throws Exception {
        when(logRepository.save(any(NotificationLog.class)))
                .thenAnswer(inv -> withId(inv.getArgument(0), "log-1"));

        mockMvc.perform(post("/notifications/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipient":"alice@example.com","channel":"EMAIL",
                                 "subject":"Order #1 placed!","body":"Total: 450"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.logId").value("log-1"))
                .andExpect(jsonPath("$.recipient").value("alice@example.com"));

        ArgumentCaptor<NotificationLog> saved = ArgumentCaptor.forClass(NotificationLog.class);
        verify(logRepository).save(saved.capture());
        assertThat(saved.getValue().getChannel()).isEqualTo("EMAIL");
        assertThat(saved.getValue().getSubject()).isEqualTo("Order #1 placed!");
        assertThat(saved.getValue().getStatus()).isEqualTo("SENT");
        assertThat(saved.getValue().getSentAt()).isNotNull();
    }

    @Test
    void send_missingRecipient_returns400AndStoresNothing() throws Exception {
        mockMvc.perform(post("/notifications/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"subject\":\"s\",\"body\":\"b\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("recipient and channel are required"));

        verifyNoInteractions(logRepository);
    }

    @Test
    void send_blankChannel_returns400() throws Exception {
        mockMvc.perform(post("/notifications/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipient\":\"alice@example.com\",\"channel\":\" \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(logRepository);
    }

    @Test
    void logs_returnsEntriesForRecipient() throws Exception {
        when(logRepository.findByRecipient("alice@example.com")).thenReturn(List.of(
                withId(new NotificationLog("alice@example.com", "EMAIL", "Order #1 placed!", "b", "SENT"), "a"),
                withId(new NotificationLog("alice@example.com", "EMAIL", "Order #1 update", "b", "SENT"), "b")));

        mockMvc.perform(get("/notifications/logs/alice@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].subject").value("Order #1 placed!"));
    }

    @Test
    void logs_unknownRecipient_returnsEmptyList() throws Exception {
        when(logRepository.findByRecipient("nobody@example.com")).thenReturn(List.of());

        mockMvc.perform(get("/notifications/logs/nobody@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
