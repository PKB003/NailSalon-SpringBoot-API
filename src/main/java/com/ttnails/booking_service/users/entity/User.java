package com.ttnails.booking_service.users.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ttnails.booking_service.bookings.entity.Booking;
import com.ttnails.booking_service.common.enums.Gender;
import jakarta.persistence.*;
import lombok.*;


import java.time.LocalDate;
import java.util.*;

@Entity
@Table(name = "app_user")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {
    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String name;
    @Column(unique = true)
    private String phone;
    private boolean isVerifiedPhone;
    @Column(unique = true)
    private String email;
    private boolean isVerifiedEmail;
    @JsonIgnore
    private String password;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "roles", nullable = false)
    private Set<String> roles = new HashSet<>();
    private LocalDate dob;
    private String address;
    @Enumerated(EnumType.STRING)
    private Gender gender;
    @OneToMany(mappedBy = "user", cascade = {CascadeType.PERSIST, CascadeType.MERGE}, orphanRemoval = true)
    private List<Booking> bookingList = new ArrayList<>();

}
