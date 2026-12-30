package com.cryptic.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String name;

    @Column(nullable = true)
    private String phone;

    @Column(name = "password_hash")
    private String passwordHash;  // nullable — OAuth2 users have no password

    // Plain varchar, not a Postgres named enum: the schema comes from Hibernate
    // (Flyway is paused), and Hibernate cannot create a named enum type.
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Column(name = "provider")
    private String provider;      // "google", "github", null for local

    @Column(name = "provider_id")
    private String providerId;    // Google sub / GitHub id

    @Column(name = "profile_complete", nullable = false)
    private boolean profileComplete = true;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.LAZY)
    private List<Address> addresses = new ArrayList<>();

    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.LAZY)
    private FoodPreferences preferences;

    protected User() {}

    // Constructor for local registration (password required)
    public User(String name, String email, String phone,
                String passwordHash, Role role) {
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.role = role;
        this.profileComplete = true;
    }

    // Constructor for OAuth2 (no password, profile may be incomplete)
    public User(String name, String email, String provider, String providerId) {
        this.name = name;
        this.email = email;
        this.provider = provider;
        this.providerId = providerId;
        this.role = Role.CUSTOMER;
        this.profileComplete = false;
    }

    public void completeProfile(String name, String phone) {
        this.name = name;
        this.phone = phone;
        this.profileComplete = true;
    }

    // getters
    public Long getId()                { return id; }
    public String getEmail()           { return email; }
    public String getName()            { return name; }
    public String getPhone()           { return phone; }
    @JsonIgnore   // never serialize credentials into API responses
    public String getPasswordHash()    { return passwordHash; }
    public Role getRole()              { return role; }
    public String getProvider()        { return provider; }
    public String getProviderId()      { return providerId; }
    public boolean isProfileComplete() { return profileComplete; }
    public List<Address> getAddresses(){ return addresses; }
    public FoodPreferences getPreferences() { return preferences; }
}