package com.cryptic.controller;

import com.cryptic.config.JwtProperties;
import com.cryptic.config.SecurityConfig;
import com.cryptic.controllers.UserController;
import com.cryptic.model.Address;
import com.cryptic.model.Role;
import com.cryptic.model.User;
import com.cryptic.security.JwtService;
import com.cryptic.service.OAuth2FailureHandler;
import com.cryptic.service.OAuth2SuccessHandler;
import com.cryptic.service.OAuth2UserService;
import com.cryptic.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Who may read whose data. Real tokens go through the real filter chain. */
@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, JwtService.class, JwtProperties.class})
class UserAccessTest {

    private static final long ALICE = 1L;
    private static final long BOB = 2L;

    @Autowired MockMvc mockMvc;
    @Autowired JwtService jwtService;
    @MockBean UserService userService;
    @MockBean OAuth2UserService oAuth2UserService;
    @MockBean OAuth2SuccessHandler oAuth2SuccessHandler;
    @MockBean OAuth2FailureHandler oAuth2FailureHandler;

    @BeforeEach
    void setUp() {
        User alice = new User("Alice", "alice@example.com", "9000000001", "hash", Role.CUSTOMER);
        ReflectionTestUtils.setField(alice, "id", ALICE);
        Address home = new Address(alice, "Home", "12 MG Road", "Bengaluru", "560001", true);
        when(userService.findById(ALICE)).thenReturn(Optional.of(alice));
        when(userService.getAddresses(ALICE)).thenReturn(List.of(home));
        when(userService.getDefaultAddress(ALICE)).thenReturn(Optional.of(home));
    }

    private ResultActions getAs(long callerId, String role, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization",
                "Bearer " + jwtService.generateToken(callerId, "caller@example.com", role)));
    }

    @Test
    void me_returnsTheTokensUser() throws Exception {
        getAs(ALICE, "CUSTOMER", "/users/me")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        getAs(ALICE, "CUSTOMER", "/users/me/addresses/default")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Bengaluru"));
    }

    @Test
    void me_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void contact_isForDriverAndAdmin_andExposesOnlyContactFields() throws Exception {
        for (String role : List.of("DRIVER", "ADMIN")) {
            getAs(50L, role, "/users/1/contact")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(3))
                    .andExpect(jsonPath("$.id").value(1))
                    .andExpect(jsonPath("$.name").value("Alice"))
                    .andExpect(jsonPath("$.email").value("alice@example.com"));
        }
        getAs(BOB, "CUSTOMER", "/users/1/contact").andExpect(status().isForbidden());
    }

    @Test
    void userDataById_isForSelfAndAdminOnly() throws Exception {
        for (String path : List.of("/users/1", "/users/1/addresses", "/users/1/addresses/default")) {
            getAs(ALICE, "CUSTOMER", path).andExpect(status().isOk());
            getAs(99L, "ADMIN", path).andExpect(status().isOk());
            getAs(BOB, "CUSTOMER", path).andExpect(status().isForbidden());
            getAs(50L, "DRIVER", path).andExpect(status().isForbidden());
        }
    }

    private ResultActions postAddressAs(long callerId, String body) throws Exception {
        return mockMvc.perform(post("/users/me/addresses")
                .header("Authorization",
                        "Bearer " + jwtService.generateToken(callerId, "caller@example.com", "CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void addMyAddress_savesForTheTokensUser_andReturns201() throws Exception {
        User alice = userService.findById(ALICE).orElseThrow();
        when(userService.addAddress(ALICE, "Work", "91 Koramangala", "Bengaluru", "560034", true))
                .thenReturn(new Address(alice, "Work", "91 Koramangala", "Bengaluru", "560034", true));

        postAddressAs(ALICE, """
                {"label":"Work","line1":"91 Koramangala","city":"Bengaluru",
                 "pincode":"560034","isDefault":true}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.label").value("Work"))
                .andExpect(jsonPath("$.isDefault").value(true));
    }

    @Test
    void addMyAddress_missingField_returns400() throws Exception {
        postAddressAs(ALICE, "{\"label\":\"Work\",\"city\":\"Bengaluru\",\"pincode\":\"560034\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void addMyAddress_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/users/me/addresses")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void myAddresses_newUserWithNoAddresses_returnsEmptyList() throws Exception {
        when(userService.getAddresses(BOB)).thenReturn(List.of());

        getAs(BOB, "CUSTOMER", "/users/me/addresses")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
