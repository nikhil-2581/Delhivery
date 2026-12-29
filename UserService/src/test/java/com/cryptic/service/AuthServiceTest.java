package com.cryptic.service;

import org.springframework.test.util.ReflectionTestUtils;
import com.cryptic.dto.AuthResponse;
import com.cryptic.dto.LoginRequest;
import com.cryptic.dto.RegisterRequest;
import com.cryptic.model.Role;
import com.cryptic.model.User;
import com.cryptic.repo.UserRepository;
import com.cryptic.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @InjectMocks AuthService authService;

    @Test
    void register_alwaysCreatesCustomer_andHashesPassword() {
        when(userRepository.findByEmail("a@x.test")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("pw")).thenReturn("HASH");
        // the database assigns the id on save; the token must carry it
        when(userRepository.save(any())).thenAnswer(i -> {
            ReflectionTestUtils.setField((Object) i.getArgument(0), "id", 7L);
            return i.getArgument(0);
        });
        when(jwtService.generateToken(7L, "a@x.test", "CUSTOMER")).thenReturn("tok");

        AuthResponse res = authService.register(
                new RegisterRequest("A", "a@x.test", "9000000001", "pw"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertEquals(Role.CUSTOMER, saved.getValue().getRole());
        assertEquals("HASH", saved.getValue().getPasswordHash());
        assertEquals("CUSTOMER", res.role());
        assertEquals("tok", res.token());
    }

    @Test
    void register_duplicateEmail_throws() {
        when(userRepository.findByEmail("a@x.test"))
                .thenReturn(Optional.of(mock(User.class)));

        assertThrows(IllegalArgumentException.class, () -> authService.register(
                new RegisterRequest("A", "a@x.test", "9000000001", "pw")));
        verify(userRepository, never()).save(any());
    }

    @Test
    void login_wrongPassword_throwsGenericError() {
        User u = new User("A", "a@x.test", "9000000001", "HASH", Role.CUSTOMER);
        when(userRepository.findByEmail("a@x.test")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("bad", "HASH")).thenReturn(false);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> authService.login(new LoginRequest("a@x.test", "bad")));
        assertEquals("Invalid email or password", e.getMessage());
    }

    @Test
    void login_oauth2OnlyUser_withNoPasswordHash_cannotLoginLocally() {
        User oauthUser = new User("G", "g@x.test", "google", "123");   // passwordHash == null
        when(userRepository.findByEmail("g@x.test")).thenReturn(Optional.of(oauthUser));

        // must be a clean 401-style error, not a NullPointerException
        assertThrows(IllegalArgumentException.class,
                () -> authService.login(new LoginRequest("g@x.test", "anything")));
    }
}
