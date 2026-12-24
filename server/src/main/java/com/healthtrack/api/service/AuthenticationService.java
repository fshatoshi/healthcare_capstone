package com.healthtrack.api.service;

import com.healthtrack.api.audit.AuditContext;
import com.healthtrack.api.audit.AuditCrypto;
import com.healthtrack.api.dto.AuthenticationRequest;
import com.healthtrack.api.dto.AuthenticationResponse;
import com.healthtrack.api.dto.RegisterRequest;
import com.healthtrack.api.entity.User;
import com.healthtrack.api.repository.UserRepository;
import com.healthtrack.api.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final AuditCrypto auditCrypto;

    public AuthenticationResponse register(RegisterRequest request) {
        var user = User.builder()
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                // V01 (sécurité) : le rôle n'est JAMAIS pris depuis la requête.
                // L'inscription publique crée uniquement des PATIENT.
                // Les comptes DOCTOR/ADMIN sont provisionnés par un administrateur.
                .role(User.Role.PATIENT)
                .dob(request.getDob())
                .language(request.getLanguage() != null ? request.getLanguage() : "fr")
                .build();
        repository.save(user);
        AuditContext.actor(user.getId(), user.getRole().name());
        var jwtToken = jwtService.generateToken(user);
        return AuthenticationResponse.builder()
                .token(jwtToken)
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .role(user.getRole().name())
                .userId(user.getId())
                .dob(user.getDob())
                .language(user.getLanguage())
                .build();
    }

    public AuthenticationResponse authenticate(AuthenticationRequest request) {
        // Empreinte du compte visé : on voit les essais répétés sur un même compte
        // sans écrire l'adresse e-mail dans le journal.
        AuditContext.detail("account", auditCrypto.fingerprint("account",
                request.getEmail().toLowerCase(Locale.ROOT)).substring(0, 16));
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getEmail(),
                        request.getPassword()
                )
        );
        var user = repository.findByEmail(request.getEmail())
                .orElseThrow();
        AuditContext.actor(user.getId(), user.getRole().name());
        var jwtToken = jwtService.generateToken(user);
        return AuthenticationResponse.builder()
                .token(jwtToken)
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .email(user.getEmail())
                .role(user.getRole().name())
                .userId(user.getId())
                .dob(user.getDob())
                .language(user.getLanguage())
                .build();
    }
}
