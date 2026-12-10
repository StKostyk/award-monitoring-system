# Authentication & Authorization Design
## Award Monitoring & Tracking System

> **Phase 10 Deliverable**: Security Architecture & Privacy Design  
> **Document Version**: 1.1  
> **Last Updated**: September 2026  
> **Author**: Stefan Kostyk  
> **Security Model**: OAuth2 + JWT + RBAC  
> **Classification**: Internal

---

## Executive Summary

This document defines the comprehensive authentication and authorization architecture for the Award Monitoring & Tracking System. The design implements OAuth2 with JWT tokens for stateless authentication and a hybrid RBAC/ABAC model for fine-grained authorization, ensuring secure access control across all system components.

### Key Security Features

| **Feature** | **Technology** | **Purpose** |
|-------------|----------------|-------------|
| **Authentication** | OAuth2 + JWT | Secure, stateless identity verification |
| **Authorization** | RBAC + ABAC | Fine-grained access control |
| **MFA** | TOTP + SMS + Email | Enhanced authentication security |
| **Session Management** | Stateless JWT + Redis | Scalable session handling |
| **Token Security** | RS256 signing + rotation | Cryptographic token protection |

---

## 1. Authentication Architecture

### 1.1 OAuth2 Flow Overview

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         OAUTH2 AUTHENTICATION FLOW                          │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  User                  Frontend              Auth Server         API Server │
│   │                       │                       │                    │    │
│   │  1. Login Request     │                       │                    │    │
│   │──────────────────────▶│                       │                    │    │
│   │                       │                       │                    │    │
│   │                       │  2. Auth Request      │                    │    │
│   │                       │──────────────────────▶│                    │    │
│   │                       │                       │                    │    │
│   │                       │  3. Login Page        │                    │    │
│   │◀─────────────────────────────────────────────│                    │    │
│   │                       │                       │                    │    │
│   │  4. Credentials       │                       │                    │    │
│   │──────────────────────────────────────────────▶│                    │    │
│   │                       │                       │                    │    │
│   │                       │  5. MFA Challenge     │                    │    │
│   │◀─────────────────────────────────────────────│                    │    │
│   │                       │                       │                    │    │
│   │  6. MFA Response      │                       │                    │    │
│   │──────────────────────────────────────────────▶│                    │    │
│   │                       │                       │                    │    │
│   │                       │  7. Tokens (JWT)      │                    │    │
│   │◀─────────────────────────────────────────────│                    │    │
│   │                       │                       │                    │    │
│   │                       │  8. API Request + JWT │                    │    │
│   │                       │───────────────────────────────────────────▶│    │
│   │                       │                       │                    │    │
│   │                       │  9. Response          │                    │    │
│   │◀──────────────────────────────────────────────────────────────────│    │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 1.2 Token Architecture

| **Token Type** | **Purpose** | **Lifetime** | **Storage** | **Refresh** |
|----------------|-------------|--------------|-------------|-------------|
| **Access Token** | API authentication | 15 minutes | Memory only | Via refresh token |
| **Refresh Token** | Obtain new access tokens | 7 days | HttpOnly cookie | Via re-authentication |
| **ID Token** | User identity claims | 1 hour | Memory only | Not refreshable |

### 1.3 JWT Structure

> Design sketch. The implemented form is recorded in [§9 Implementation Addendum](#9-implementation-addendum-september-2026).

```json
{
  "header": {
    "alg": "RS256",
    "typ": "JWT",
    "kid": "key-2025-001"
  },
  "payload": {
    "iss": "https://auth.award-system.ua",
    "sub": "user-123e4567-e89b",
    "aud": "award-api",
    "exp": 1702728000,
    "iat": 1702727100,
    "nbf": 1702727100,
    "jti": "unique-token-id-abc123",
    "roles": ["EMPLOYEE", "FACULTY_SECRETARY"],
    "permissions": ["award:read", "award:create", "award:approve:level1"],
    "org_id": "org-456",
    "org_type": "FACULTY",
    "mfa_verified": true,
    "session_id": "sess-789"
  },
  "signature": "RS256-signed-value"
}
```

### 1.4 Authentication Implementation

> Design sketch. The implemented form is recorded in [§9 Implementation Addendum](#9-implementation-addendum-september-2026).

```java
// OAuth2 Authorization Server Configuration
@Configuration
@EnableAuthorizationServer
public class AuthorizationServerConfig {
    
    @Bean
    public RegisteredClientRepository registeredClientRepository() {
        RegisteredClient webClient = RegisteredClient.withId(UUID.randomUUID().toString())
            .clientId("award-web-client")
            .clientSecret(passwordEncoder.encode(clientSecret))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .redirectUri("https://app.award-system.ua/callback")
            .scope(OidcScopes.OPENID)
            .scope(OidcScopes.PROFILE)
            .scope("awards:read")
            .scope("awards:write")
            .tokenSettings(TokenSettings.builder()
                .accessTokenTimeToLive(Duration.ofMinutes(15))
                .refreshTokenTimeToLive(Duration.ofDays(7))
                .reuseRefreshTokens(false)
                .build())
            .build();
        
        return new InMemoryRegisteredClientRepository(webClient);
    }
    
    @Bean
    public JWKSource<SecurityContext> jwkSource() {
        RSAKey rsaKey = generateRsaKey();
        JWKSet jwkSet = new JWKSet(rsaKey);
        return (jwkSelector, securityContext) -> jwkSelector.select(jwkSet);
    }
    
    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        return context -> {
            if (context.getTokenType().equals(OAuth2TokenType.ACCESS_TOKEN)) {
                UserDetails userDetails = (UserDetails) context.getPrincipal().getPrincipal();
                User user = userService.findByEmail(userDetails.getUsername());
                
                context.getClaims()
                    .claim("roles", user.getRoles().stream()
                        .map(UserRole::getRoleType)
                        .map(Enum::name)
                        .collect(Collectors.toList()))
                    .claim("permissions", permissionService.getPermissions(user))
                    .claim("org_id", user.getOrganization().getId())
                    .claim("org_type", user.getOrganization().getOrgType().name())
                    .claim("mfa_verified", context.get("mfa_verified"));
            }
        };
    }
}

// Resource Server Configuration
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class ResourceServerConfig {
    
    @Bean
    public SecurityFilterChain resourceServerSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
            .securityMatcher("/api/**")
            .authorizeHttpRequests(authz -> authz
                .requestMatchers("/api/public/**").permitAll()
                .requestMatchers("/api/health/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("SYSTEM_ADMIN")
                .requestMatchers("/api/awards/**").authenticated()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt
                    .jwtAuthenticationConverter(jwtAuthenticationConverter())))
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .build();
    }
    
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter grantedAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
        grantedAuthoritiesConverter.setAuthoritiesClaimName("permissions");
        grantedAuthoritiesConverter.setAuthorityPrefix("");
        
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>();
            
            // Add role-based authorities
            List<String> roles = jwt.getClaimAsStringList("roles");
            if (roles != null) {
                roles.forEach(role -> authorities.add(
                    new SimpleGrantedAuthority("ROLE_" + role)));
            }
            
            // Add permission-based authorities
            List<String> permissions = jwt.getClaimAsStringList("permissions");
            if (permissions != null) {
                permissions.forEach(permission -> authorities.add(
                    new SimpleGrantedAuthority(permission)));
            }
            
            return authorities;
        });
        
        return converter;
    }
}
```

---

## 2. Multi-Factor Authentication (MFA)

### 2.1 MFA Strategy

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                        MFA STRATEGY MATRIX                                  │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Risk Level Assessment                        MFA Requirement               │
│                                                                             │
│  ┌─────────────────────────────────────┐     ┌─────────────────────────┐   │
│  │ LOW RISK                            │     │ Optional                │   │
│  │ - Known device                      │────▶│ - Email verification   │   │
│  │ - Normal location                   │     │   available             │   │
│  │ - Normal time                       │     └─────────────────────────┘   │
│  └─────────────────────────────────────┘                                   │
│                                                                             │
│  ┌─────────────────────────────────────┐     ┌─────────────────────────┐   │
│  │ MEDIUM RISK                         │     │ Required (Choice)       │   │
│  │ - New device                        │────▶│ - TOTP                  │   │
│  │ - Different location                │     │ - SMS                   │   │
│  │ - Unusual time                      │     │ - Email                 │   │
│  └─────────────────────────────────────┘     └─────────────────────────┘   │
│                                                                             │
│  ┌─────────────────────────────────────┐     ┌─────────────────────────┐   │
│  │ HIGH RISK                           │     │ Required (Strong)       │   │
│  │ - Admin access                      │────▶│ - TOTP mandatory        │   │
│  │ - Sensitive operation               │     │ - Hardware key option   │   │
│  │ - Multiple failed attempts          │     └─────────────────────────┘   │
│  └─────────────────────────────────────┘                                   │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 2.2 MFA Methods

| **Method** | **Security Level** | **User Experience** | **Recovery** | **Use Case** |
|------------|-------------------|---------------------|--------------|--------------|
| **TOTP** (Authenticator App) | High | Medium | Backup codes | Default for all users |
| **SMS** | Medium | High | Phone verification | Fallback option |
| **Email** | Medium | High | Email verification | Low-risk scenarios |
| **Hardware Key** (WebAuthn) | Very High | Medium | Admin recovery | Admin accounts |

### 2.3 MFA Implementation

```java
// MFA Service
@Service
public class MfaService {
    
    private final TotpService totpService;
    private final SmsService smsService;
    private final EmailService emailService;
    private final WebAuthnService webAuthnService;
    private final RiskAssessmentService riskService;
    
    /**
     * Determine if MFA is required based on risk assessment
     */
    public MfaRequirement assessMfaRequirement(User user, AuthenticationContext context) {
        RiskLevel risk = riskService.assessLoginRisk(user, context);
        
        // Admin always requires MFA
        if (user.hasRole(RoleType.SYSTEM_ADMIN) || user.hasRole(RoleType.RECTOR)) {
            return MfaRequirement.required(MfaStrength.HIGH);
        }
        
        return switch (risk) {
            case LOW -> MfaRequirement.optional();
            case MEDIUM -> MfaRequirement.required(MfaStrength.STANDARD);
            case HIGH -> MfaRequirement.required(MfaStrength.HIGH);
            case CRITICAL -> MfaRequirement.blocked(); // Block and notify
        };
    }
    
    /**
     * Initialize MFA challenge based on user preference
     */
    public MfaChallenge initiateMfaChallenge(User user, MfaMethod preferredMethod) {
        return switch (preferredMethod) {
            case TOTP -> initiateTotpChallenge(user);
            case SMS -> initiateSmsChallenge(user);
            case EMAIL -> initiateEmailChallenge(user);
            case HARDWARE_KEY -> initiateWebAuthnChallenge(user);
        };
    }
    
    private MfaChallenge initiateTotpChallenge(User user) {
        if (!user.hasTotpEnabled()) {
            throw new MfaNotConfiguredException("TOTP not configured for user");
        }
        
        return MfaChallenge.builder()
            .challengeId(UUID.randomUUID().toString())
            .userId(user.getId())
            .method(MfaMethod.TOTP)
            .expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
            .build();
    }
    
    private MfaChallenge initiateSmsChallenge(User user) {
        String code = generateSecureCode(6);
        String maskedPhone = maskPhoneNumber(user.getPhoneNumber());
        
        // Store challenge
        MfaChallenge challenge = MfaChallenge.builder()
            .challengeId(UUID.randomUUID().toString())
            .userId(user.getId())
            .method(MfaMethod.SMS)
            .code(passwordEncoder.encode(code))
            .expiresAt(Instant.now().plus(Duration.ofMinutes(5)))
            .metadata(Map.of("masked_phone", maskedPhone))
            .build();
        
        challengeRepository.save(challenge);
        
        // Send SMS
        smsService.sendVerificationCode(user.getPhoneNumber(), code);
        
        return challenge.withoutCode(); // Don't expose code
    }
    
    /**
     * Verify MFA response
     */
    public MfaVerificationResult verifyMfa(String challengeId, String response) {
        MfaChallenge challenge = challengeRepository.findById(challengeId)
            .orElseThrow(() -> new InvalidChallengeException("Challenge not found"));
        
        if (challenge.isExpired()) {
            auditService.logMfaFailure(challenge.getUserId(), "Challenge expired");
            return MfaVerificationResult.expired();
        }
        
        boolean verified = switch (challenge.getMethod()) {
            case TOTP -> totpService.verify(
                getUserTotpSecret(challenge.getUserId()), response);
            case SMS, EMAIL -> passwordEncoder.matches(response, challenge.getCode());
            case HARDWARE_KEY -> webAuthnService.verifyAssertion(challenge, response);
        };
        
        if (verified) {
            auditService.logMfaSuccess(challenge.getUserId(), challenge.getMethod());
            challengeRepository.delete(challenge);
            return MfaVerificationResult.success();
        } else {
            auditService.logMfaFailure(challenge.getUserId(), "Invalid code");
            incrementFailedAttempts(challenge);
            return MfaVerificationResult.failed();
        }
    }
}

// TOTP Service
@Service
public class TotpService {
    
    private static final int CODE_DIGITS = 6;
    private static final int TIME_STEP_SECONDS = 30;
    private static final int ALLOWED_TIME_SKEW = 1; // Allow 1 step before/after
    
    public String generateSecret() {
        byte[] buffer = new byte[20];
        new SecureRandom().nextBytes(buffer);
        return Base32.encode(buffer);
    }
    
    public String generateQrCodeUri(String secret, String userEmail, String issuer) {
        return String.format(
            "otpauth://totp/%s:%s?secret=%s&issuer=%s&algorithm=SHA1&digits=%d&period=%d",
            URLEncoder.encode(issuer, StandardCharsets.UTF_8),
            URLEncoder.encode(userEmail, StandardCharsets.UTF_8),
            secret,
            URLEncoder.encode(issuer, StandardCharsets.UTF_8),
            CODE_DIGITS,
            TIME_STEP_SECONDS
        );
    }
    
    public boolean verify(String secret, String code) {
        long currentTimeStep = System.currentTimeMillis() / 1000 / TIME_STEP_SECONDS;
        
        // Check current and adjacent time steps for clock skew
        for (int i = -ALLOWED_TIME_SKEW; i <= ALLOWED_TIME_SKEW; i++) {
            String expectedCode = generateCode(secret, currentTimeStep + i);
            if (MessageDigest.isEqual(expectedCode.getBytes(), code.getBytes())) {
                return true;
            }
        }
        return false;
    }
    
    private String generateCode(String secret, long timeStep) {
        byte[] key = Base32.decode(secret);
        byte[] data = ByteBuffer.allocate(8).putLong(timeStep).array();
        
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24) |
                        ((hash[offset + 1] & 0xFF) << 16) |
                        ((hash[offset + 2] & 0xFF) << 8) |
                        (hash[offset + 3] & 0xFF);
            
            int otp = binary % (int) Math.pow(10, CODE_DIGITS);
            return String.format("%0" + CODE_DIGITS + "d", otp);
        } catch (Exception e) {
            throw new RuntimeException("TOTP generation failed", e);
        }
    }
}
```

---

## 3. Role-Based Access Control (RBAC)

### 3.1 Role Hierarchy

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           ROLE HIERARCHY                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│                        ┌─────────────────┐                                  │
│                        │   SYSTEM_ADMIN  │                                  │
│                        │  (Full Access)  │                                  │
│                        └────────┬────────┘                                  │
│                                 │                                           │
│                    ┌────────────┴────────────┐                              │
│                    │                         │                              │
│            ┌───────┴───────┐         ┌───────┴───────┐                     │
│            │    RECTOR     │         │  GDPR_OFFICER │                     │
│            │ (University)  │         │ (Compliance)  │                     │
│            └───────┬───────┘         └───────────────┘                     │
│                    │                                                        │
│            ┌───────┴───────┐                                               │
│            │RECTOR_SECRETARY│                                               │
│            │(Rector Office) │                                               │
│            └───────┬───────┘                                               │
│                    │                                                        │
│            ┌───────┴───────┐                                               │
│            │     DEAN      │                                               │
│            │  (Faculty)    │                                               │
│            └───────┬───────┘                                               │
│                    │                                                        │
│          ┌─────────┴─────────┐                                             │
│          │ FACULTY_SECRETARY │                                             │
│          │   (Department)    │                                             │
│          └─────────┬─────────┘                                             │
│                    │                                                        │
│            ┌───────┴───────┐                                               │
│            │   EMPLOYEE    │                                               │
│            │   (Basic)     │                                               │
│            └───────────────┘                                               │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 3.2 Role Definitions

| **Role** | **Scope** | **Description** | **Typical Users** |
|----------|-----------|-----------------|-------------------|
| `EMPLOYEE` | Personal | Basic system access | All employees |
| `FACULTY_SECRETARY` | Department | First-level approval | Administrative staff |
| `DEAN` | Faculty | Faculty-level approval | Faculty deans |
| `RECTOR_SECRETARY` | University | High-level processing | Rector's office |
| `RECTOR` | University | Final approval authority | University rector |
| `SYSTEM_ADMIN` | System | Technical administration | IT administrators |
| `GDPR_OFFICER` | Compliance | Data protection oversight | DPO role |

### 3.3 Permission Matrix

| **Permission** | **EMPLOYEE** | **FAC_SEC** | **DEAN** | **RECT_SEC** | **RECTOR** | **ADMIN** | **GDPR** |
|----------------|:------------:|:-----------:|:--------:|:------------:|:----------:|:---------:|:--------:|
| `award:read:own` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `analytics:read:own` | ✅ | ✅ | ✅ | ✅ | ✅ | - | - |
| `analytics:read:department` | - | ✅ | ✅ | ✅ | ✅ | - | - |
| `analytics:read:faculty` | - | - | ✅ | ✅ | ✅ | - | - |
| `analytics:read:university` | - | - | - | ✅ | ✅ | - | - |
| `award:read:department` | - | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| `award:read:faculty` | - | - | ✅ | ✅ | ✅ | ✅ | ✅ |
| `award:read:all` | - | - | - | ✅ | ✅ | ✅ | ✅ |
| `award:create` | ✅ | ✅ | ✅ | ✅ | ✅ | - | - |
| `award:update:own` | ✅ | ✅ | ✅ | ✅ | ✅ | - | - |
| `award:approve:level1` | - | ✅ | ✅ | ✅ | ✅ | - | - |
| `award:approve:level2` | - | - | ✅ | ✅ | ✅ | - | - |
| `award:approve:level3` | - | - | - | ✅ | ✅ | - | - |
| `award:approve:final` | - | - | - | - | ✅ | - | - |
| `user:read:all` | - | - | - | - | - | ✅ | ✅ |
| `user:read:scope` | - | ✅ | ✅ | ✅ | ✅ | - | - |
| `user:manage` | - | - | - | - | - | ✅ | - |
| `user:manage:scope` | - | ✅ | ✅ | ✅ | ✅ | - | - |
| `system:configure` | - | - | - | - | - | ✅ | - |
| `data:export` | - | - | - | - | - | ✅ | ✅ |
| `consent:manage` | - | - | - | - | - | - | ✅ |
| `legal-hold:manage` | - | - | - | - | - | - | ✅ |
| `compliance:read` | - | - | - | - | - | - | ✅ |
| `audit:read` | - | - | - | - | - | ✅ | ✅ |

Command centre (9.4.5): a faculty secretary whose role is held on a faculty may read that faculty in
`GET /analytics/units/{id}` (department comparison and top people, which add up the departments the role already
reads); the faculty stays out of `GET /analytics/units` and of the export. `POST /analytics/units/{id}/reminders`
takes `analytics:read:department` plus an own or delegated `FACULTY_SECRETARY` or `DEAN` role whose scope covers the
department (403 otherwise); the rector and the rector's secretary cannot remind.

Personal sections (9.4.6): `analytics:read:own` belongs to the roles that enter awards (`EMPLOYEE` and the approval
roles), so a `SYSTEM_ADMIN` or `GDPR_OFFICER` holding no other role gets 403 from `GET /analytics/me` and no «My
dashboard». `award:read:own` stays with every role: the award read endpoints are gated on it and the data protection
officer's oversight reads go through them; the browser application offers «My awards» only with `award:create`.

### 3.4 RBAC Implementation

> Design sketch. The implemented form is recorded in [§9 Implementation Addendum](#9-implementation-addendum-september-2026).

```java
// Permission Constants
public final class Permissions {
    // Award permissions
    public static final String AWARD_READ_OWN = "award:read:own";
    public static final String AWARD_READ_DEPARTMENT = "award:read:department";
    public static final String AWARD_READ_FACULTY = "award:read:faculty";
    public static final String AWARD_READ_ALL = "award:read:all";
    public static final String AWARD_CREATE = "award:create";
    public static final String AWARD_UPDATE_OWN = "award:update:own";
    public static final String AWARD_APPROVE_LEVEL1 = "award:approve:level1";
    public static final String AWARD_APPROVE_LEVEL2 = "award:approve:level2";
    public static final String AWARD_APPROVE_LEVEL3 = "award:approve:level3";
    public static final String AWARD_APPROVE_FINAL = "award:approve:final";
    
    // User permissions
    public static final String USER_READ_ALL = "user:read:all";
    public static final String USER_MANAGE = "user:manage";
    
    // System permissions
    public static final String SYSTEM_CONFIGURE = "system:configure";
    public static final String DATA_EXPORT = "data:export";
    public static final String CONSENT_MANAGE = "consent:manage";
    public static final String LEGAL_HOLD_MANAGE = "legal-hold:manage";
    public static final String COMPLIANCE_READ = "compliance:read";
    public static final String AUDIT_READ = "audit:read";
}

// Role-Permission Mapping Service
@Service
public class RolePermissionService {
    
    private static final Map<RoleType, Set<String>> ROLE_PERMISSIONS = Map.of(
        RoleType.EMPLOYEE, Set.of(
            Permissions.AWARD_READ_OWN,
            Permissions.AWARD_CREATE,
            Permissions.AWARD_UPDATE_OWN
        ),
        RoleType.FACULTY_SECRETARY, Set.of(
            Permissions.AWARD_READ_OWN,
            Permissions.AWARD_READ_DEPARTMENT,
            Permissions.AWARD_CREATE,
            Permissions.AWARD_UPDATE_OWN,
            Permissions.AWARD_APPROVE_LEVEL1
        ),
        RoleType.DEAN, Set.of(
            Permissions.AWARD_READ_OWN,
            Permissions.AWARD_READ_DEPARTMENT,
            Permissions.AWARD_READ_FACULTY,
            Permissions.AWARD_CREATE,
            Permissions.AWARD_UPDATE_OWN,
            Permissions.AWARD_APPROVE_LEVEL1,
            Permissions.AWARD_APPROVE_LEVEL2
        ),
        // ... more roles
        RoleType.SYSTEM_ADMIN, Set.of(
            Permissions.AWARD_READ_ALL,
            Permissions.USER_READ_ALL,
            Permissions.USER_MANAGE,
            Permissions.SYSTEM_CONFIGURE,
            Permissions.DATA_EXPORT,
            Permissions.AUDIT_READ
        )
    );
    
    public Set<String> getPermissionsForRole(RoleType role) {
        return ROLE_PERMISSIONS.getOrDefault(role, Set.of());
    }
    
    public Set<String> getPermissionsForUser(User user) {
        return user.getRoles().stream()
            .filter(UserRole::isCurrentlyValid)
            .map(UserRole::getRoleType)
            .flatMap(role -> getPermissionsForRole(role).stream())
            .collect(Collectors.toSet());
    }
}

// Method Security with RBAC
@Service
public class AwardService {
    
    @PreAuthorize("hasAuthority('award:create')")
    public Award createAward(AwardCreateRequest request) {
        User currentUser = getCurrentUser();
        
        Award award = Award.builder()
            .userId(currentUser.getId())
            .title(request.getTitle())
            .categoryId(request.getCategoryId())
            .status(AwardStatus.DRAFT)
            .build();
        
        return awardRepository.save(award);
    }
    
    @PreAuthorize("hasAuthority('award:approve:level1') or " +
                  "hasAuthority('award:approve:level2') or " +
                  "hasAuthority('award:approve:final')")
    @PostAuthorize("@awardSecurityService.canAccessAward(returnObject, authentication)")
    public Award getAwardForApproval(Long awardId) {
        return awardRepository.findById(awardId)
            .orElseThrow(() -> new NotFoundException("Award not found"));
    }
    
    @PreAuthorize("@awardSecurityService.canApproveAtLevel(#request.awardId, authentication)")
    public ApprovalResult approveAward(ApprovalRequest request) {
        // Approval logic
    }
}

// Custom Security Service for Complex Authorization
@Service
public class AwardSecurityService {
    
    public boolean canAccessAward(Award award, Authentication authentication) {
        CustomUserPrincipal principal = (CustomUserPrincipal) authentication.getPrincipal();
        
        // Owner can always access
        if (award.getUserId().equals(principal.getUserId())) {
            return true;
        }
        
        // Check organizational scope
        Set<String> authorities = authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toSet());
        
        if (authorities.contains(Permissions.AWARD_READ_ALL)) {
            return true;
        }
        
        if (authorities.contains(Permissions.AWARD_READ_FACULTY)) {
            return isInSameFaculty(award, principal);
        }
        
        if (authorities.contains(Permissions.AWARD_READ_DEPARTMENT)) {
            return isInSameDepartment(award, principal);
        }
        
        return false;
    }
    
    public boolean canApproveAtLevel(Long awardId, Authentication authentication) {
        Award award = awardRepository.findById(awardId).orElse(null);
        if (award == null) return false;
        
        AwardRequest request = award.getRequest();
        if (request == null) return false;
        
        ApprovalLevel requiredLevel = request.getCurrentLevel();
        Set<String> authorities = getAuthorities(authentication);
        
        return switch (requiredLevel) {
            case FACULTY_SECRETARY -> authorities.contains(Permissions.AWARD_APPROVE_LEVEL1);
            case DEAN -> authorities.contains(Permissions.AWARD_APPROVE_LEVEL2);
            case RECTOR_SECRETARY -> authorities.contains(Permissions.AWARD_APPROVE_LEVEL3);
            case RECTOR -> authorities.contains(Permissions.AWARD_APPROVE_FINAL);
        };
    }
}
```

---

## 4. Attribute-Based Access Control (ABAC)

### 4.1 ABAC Policy Model

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          ABAC POLICY MODEL                                  │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  Subject Attributes          Resource Attributes       Environmental        │
│  (Who is requesting)         (What is requested)       Attributes           │
│                                                        (Context)            │
│  ┌─────────────────┐        ┌─────────────────┐       ┌─────────────────┐  │
│  │ - User ID       │        │ - Resource Type │       │ - Time of Day   │  │
│  │ - Roles         │        │ - Owner ID      │       │ - IP Address    │  │
│  │ - Department    │        │ - Department    │       │ - Device Type   │  │
│  │ - Faculty       │        │ - Status        │       │ - Location      │  │
│  │ - Clearance     │        │ - Sensitivity   │       │ - Risk Level    │  │
│  └────────┬────────┘        └────────┬────────┘       └────────┬────────┘  │
│           │                          │                         │           │
│           └──────────────────────────┼─────────────────────────┘           │
│                                      │                                      │
│                                      ▼                                      │
│                          ┌─────────────────────┐                           │
│                          │   POLICY ENGINE     │                           │
│                          │                     │                           │
│                          │  IF subject.role    │                           │
│                          │     IN [DEAN]       │                           │
│                          │  AND resource.dept  │                           │
│                          │     IN subject.depts│                           │
│                          │  AND env.risk       │                           │
│                          │     < HIGH          │                           │
│                          │  THEN PERMIT        │                           │
│                          │                     │                           │
│                          └──────────┬──────────┘                           │
│                                     │                                      │
│                                     ▼                                      │
│                          ┌─────────────────────┐                           │
│                          │  PERMIT / DENY      │                           │
│                          └─────────────────────┘                           │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 4.2 ABAC Policy Examples

| **Policy** | **Subject** | **Resource** | **Action** | **Environment** | **Effect** |
|------------|-------------|--------------|------------|-----------------|------------|
| Award Owner Access | user.id = resource.owner_id | Award | READ, UPDATE | Any | PERMIT |
| Department Award View | user.dept ∈ resource.depts | Award | READ | Any | PERMIT |
| Faculty Approval | user.role = DEAN AND user.faculty = resource.faculty | Award | APPROVE | risk < HIGH | PERMIT |
| Off-Hours Restriction | user.role ≠ ADMIN | System Config | * | time ∉ [9:00-18:00] | DENY |
| High-Risk Block | Any | Sensitive Data | * | risk = CRITICAL | DENY |

### 4.3 ABAC Implementation

```java
// ABAC Policy Engine
@Service
public class AbacPolicyEngine {
    
    private final List<AbacPolicy> policies;
    
    /**
     * Evaluate access request against all applicable policies
     */
    public AccessDecision evaluate(AccessRequest request) {
        SubjectAttributes subject = extractSubjectAttributes(request);
        ResourceAttributes resource = extractResourceAttributes(request);
        EnvironmentAttributes environment = extractEnvironmentAttributes(request);
        
        // Find applicable policies
        List<AbacPolicy> applicablePolicies = policies.stream()
            .filter(policy -> policy.appliesTo(subject, resource, request.getAction()))
            .collect(Collectors.toList());
        
        // Evaluate policies (deny-overrides combining algorithm)
        for (AbacPolicy policy : applicablePolicies) {
            PolicyResult result = policy.evaluate(subject, resource, environment);
            
            if (result == PolicyResult.DENY) {
                auditService.logAccessDenied(request, policy.getName());
                return AccessDecision.deny(policy.getDenyReason());
            }
        }
        
        // Check if any policy permitted
        boolean anyPermit = applicablePolicies.stream()
            .anyMatch(p -> p.evaluate(subject, resource, environment) == PolicyResult.PERMIT);
        
        if (anyPermit) {
            auditService.logAccessPermitted(request);
            return AccessDecision.permit();
        }
        
        // Default deny
        return AccessDecision.deny("No applicable permit policy");
    }
}

// ABAC Policy Definition
public interface AbacPolicy {
    String getName();
    boolean appliesTo(SubjectAttributes subject, ResourceAttributes resource, String action);
    PolicyResult evaluate(SubjectAttributes subject, ResourceAttributes resource, 
                         EnvironmentAttributes environment);
    String getDenyReason();
}

// Example: Organizational Scope Policy
@Component
public class OrganizationalScopePolicy implements AbacPolicy {
    
    @Override
    public String getName() {
        return "ORGANIZATIONAL_SCOPE";
    }
    
    @Override
    public boolean appliesTo(SubjectAttributes subject, ResourceAttributes resource, String action) {
        return resource.getType().equals("AWARD") && action.equals("READ");
    }
    
    @Override
    public PolicyResult evaluate(SubjectAttributes subject, ResourceAttributes resource,
                                 EnvironmentAttributes environment) {
        // System admins can access all
        if (subject.hasRole("SYSTEM_ADMIN")) {
            return PolicyResult.PERMIT;
        }
        
        // Owner can always access
        if (subject.getUserId().equals(resource.getOwnerId())) {
            return PolicyResult.PERMIT;
        }
        
        // Check organizational hierarchy
        OrgHierarchy subjectOrg = subject.getOrganizationHierarchy();
        OrgHierarchy resourceOrg = resource.getOrganizationHierarchy();
        
        // Dean can access faculty awards
        if (subject.hasRole("DEAN") && subjectOrg.getFacultyId().equals(resourceOrg.getFacultyId())) {
            return PolicyResult.PERMIT;
        }
        
        // Faculty Secretary can access department awards
        if (subject.hasRole("FACULTY_SECRETARY") && 
            subjectOrg.getDepartmentId().equals(resourceOrg.getDepartmentId())) {
            return PolicyResult.PERMIT;
        }
        
        return PolicyResult.NOT_APPLICABLE;
    }
    
    @Override
    public String getDenyReason() {
        return "User does not have organizational access to this resource";
    }
}

// Risk-Based Access Policy
@Component
public class RiskBasedAccessPolicy implements AbacPolicy {
    
    @Override
    public String getName() {
        return "RISK_BASED_ACCESS";
    }
    
    @Override
    public boolean appliesTo(SubjectAttributes subject, ResourceAttributes resource, String action) {
        return resource.getSensitivity() == Sensitivity.HIGH;
    }
    
    @Override
    public PolicyResult evaluate(SubjectAttributes subject, ResourceAttributes resource,
                                 EnvironmentAttributes environment) {
        // Block high-risk access to sensitive resources
        if (environment.getRiskLevel() == RiskLevel.CRITICAL) {
            return PolicyResult.DENY;
        }
        
        // Require MFA verification for high risk
        if (environment.getRiskLevel() == RiskLevel.HIGH && !subject.isMfaVerified()) {
            return PolicyResult.DENY;
        }
        
        return PolicyResult.PERMIT;
    }
    
    @Override
    public String getDenyReason() {
        return "Access denied due to elevated risk level";
    }
}
```

---

## 5. Token Security & Management

### 5.1 Token Lifecycle

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          TOKEN LIFECYCLE                                    │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  ┌─────────┐    ┌─────────┐    ┌─────────┐    ┌─────────┐    ┌─────────┐  │
│  │ Issue   │───▶│ Active  │───▶│ Refresh │───▶│ Rotate  │───▶│ Revoke  │  │
│  └─────────┘    └─────────┘    └─────────┘    └─────────┘    └─────────┘  │
│                      │              │              │              │         │
│                      │              │              │              │         │
│                      ▼              ▼              ▼              ▼         │
│               ┌───────────────────────────────────────────────────────┐    │
│               │                    REDIS CACHE                         │    │
│               │  - Active tokens                                       │    │
│               │  - Blacklisted tokens                                  │    │
│               │  - Session metadata                                    │    │
│               └───────────────────────────────────────────────────────┘    │
│                                                                             │
│  Token Security Features:                                                   │
│  ├── RS256 asymmetric signing                                              │
│  ├── Key rotation every 90 days                                            │
│  ├── Token binding to session                                              │
│  ├── Refresh token rotation on use                                         │
│  └── Immediate revocation capability                                       │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 5.2 Token Security Implementation

```java
// Token Management Service
@Service
public class TokenManagementService {
    
    private final RedisTemplate<String, Object> redisTemplate;
    private final JwtEncoder jwtEncoder;
    
    private static final String BLACKLIST_PREFIX = "token:blacklist:";
    private static final String SESSION_PREFIX = "session:";
    
    /**
     * Issue new access token with session binding
     */
    public TokenPair issueTokens(User user, String sessionId) {
        Instant now = Instant.now();
        
        // Access token (short-lived)
        JwtClaimsSet accessClaims = JwtClaimsSet.builder()
            .issuer(issuerUri)
            .subject(user.getId().toString())
            .audience(List.of("award-api"))
            .issuedAt(now)
            .expiresAt(now.plus(Duration.ofMinutes(15)))
            .claim("session_id", sessionId)
            .claim("roles", getRoleNames(user))
            .claim("permissions", getPermissions(user))
            .build();
        
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(accessClaims)).getTokenValue();
        
        // Refresh token (long-lived)
        String refreshToken = generateRefreshToken();
        
        // Store refresh token in Redis
        RefreshTokenData tokenData = RefreshTokenData.builder()
            .userId(user.getId())
            .sessionId(sessionId)
            .createdAt(now)
            .expiresAt(now.plus(Duration.ofDays(7)))
            .build();
        
        redisTemplate.opsForValue().set(
            "refresh:" + refreshToken,
            tokenData,
            Duration.ofDays(7)
        );
        
        return new TokenPair(accessToken, refreshToken);
    }
    
    /**
     * Refresh access token with rotation
     */
    public TokenPair refreshTokens(String refreshToken) {
        String key = "refresh:" + refreshToken;
        RefreshTokenData tokenData = (RefreshTokenData) redisTemplate.opsForValue().get(key);
        
        if (tokenData == null || tokenData.isExpired()) {
            throw new InvalidTokenException("Invalid or expired refresh token");
        }
        
        User user = userRepository.findById(tokenData.getUserId())
            .orElseThrow(() -> new UserNotFoundException("User not found"));
        
        // Rotate refresh token
        redisTemplate.delete(key);
        
        // Issue new token pair
        return issueTokens(user, tokenData.getSessionId());
    }
    
    /**
     * Revoke token (add to blacklist)
     */
    public void revokeToken(String token) {
        try {
            Jwt jwt = jwtDecoder.decode(token);
            String jti = jwt.getId();
            Instant expiry = jwt.getExpiresAt();
            
            // Add to blacklist until original expiry
            Duration ttl = Duration.between(Instant.now(), expiry);
            if (!ttl.isNegative()) {
                redisTemplate.opsForValue().set(
                    BLACKLIST_PREFIX + jti,
                    "revoked",
                    ttl
                );
            }
            
            auditService.logTokenRevocation(jwt.getSubject(), jti);
        } catch (JwtException e) {
            log.warn("Failed to decode token for revocation", e);
        }
    }
    
    /**
     * Check if token is blacklisted
     */
    public boolean isTokenBlacklisted(String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(BLACKLIST_PREFIX + jti));
    }
    
    /**
     * Revoke all user sessions
     */
    public void revokeAllUserSessions(Long userId) {
        Set<String> sessionKeys = redisTemplate.keys(SESSION_PREFIX + userId + ":*");
        if (sessionKeys != null && !sessionKeys.isEmpty()) {
            redisTemplate.delete(sessionKeys);
        }
        
        auditService.logAllSessionsRevoked(userId);
    }
}

// JWT Validation with Blacklist Check
@Component
public class JwtBlacklistValidator implements OAuth2TokenValidator<Jwt> {
    
    private final TokenManagementService tokenService;
    
    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        String jti = jwt.getId();
        
        if (jti == null) {
            return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Missing token ID", null));
        }
        
        if (tokenService.isTokenBlacklisted(jti)) {
            return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Token has been revoked", null));
        }
        
        return OAuth2TokenValidatorResult.success();
    }
}
```

---

## 6. Session Management

### 6.1 Session Security

| **Feature** | **Implementation** | **Purpose** |
|-------------|-------------------|-------------|
| **Stateless Sessions** | JWT-based, no server state | Scalability |
| **Session Binding** | Token bound to session ID | Prevent token theft |
| **Concurrent Sessions** | Configurable limit (default: 3) | Reduce attack surface |
| **Session Timeout** | 30 min inactivity | Limit exposure |
| **Forced Logout** | Admin capability | Emergency response |

### 6.2 Session Implementation

```java
// Session Management Service
@Service
public class SessionManagementService {
    
    private static final int MAX_CONCURRENT_SESSIONS = 3;
    private static final Duration SESSION_TIMEOUT = Duration.ofMinutes(30);
    
    /**
     * Create new session with concurrent session control
     */
    public Session createSession(User user, DeviceInfo deviceInfo) {
        // Check concurrent sessions
        List<Session> activeSessions = getActiveSessions(user.getId());
        
        if (activeSessions.size() >= MAX_CONCURRENT_SESSIONS) {
            // Remove oldest session
            Session oldest = activeSessions.stream()
                .min(Comparator.comparing(Session::getCreatedAt))
                .orElseThrow();
            
            terminateSession(oldest.getId());
            auditService.logSessionTerminated(user.getId(), oldest.getId(), "Max sessions exceeded");
        }
        
        // Create new session
        Session session = Session.builder()
            .id(UUID.randomUUID().toString())
            .userId(user.getId())
            .deviceInfo(deviceInfo)
            .createdAt(Instant.now())
            .lastActivityAt(Instant.now())
            .expiresAt(Instant.now().plus(SESSION_TIMEOUT))
            .build();
        
        // Store in Redis
        redisTemplate.opsForValue().set(
            sessionKey(session.getId()),
            session,
            SESSION_TIMEOUT
        );
        
        // Add to user's session list
        redisTemplate.opsForSet().add(userSessionsKey(user.getId()), session.getId());
        
        auditService.logSessionCreated(user.getId(), session.getId(), deviceInfo);
        
        return session;
    }
    
    /**
     * Validate and refresh session
     */
    public Session validateSession(String sessionId) {
        Session session = (Session) redisTemplate.opsForValue().get(sessionKey(sessionId));
        
        if (session == null) {
            throw new InvalidSessionException("Session not found");
        }
        
        if (session.isExpired()) {
            terminateSession(sessionId);
            throw new SessionExpiredException("Session has expired");
        }
        
        // Refresh session timeout (sliding expiration)
        session.setLastActivityAt(Instant.now());
        session.setExpiresAt(Instant.now().plus(SESSION_TIMEOUT));
        
        redisTemplate.opsForValue().set(
            sessionKey(sessionId),
            session,
            SESSION_TIMEOUT
        );
        
        return session;
    }
    
    /**
     * Terminate session
     */
    public void terminateSession(String sessionId) {
        Session session = (Session) redisTemplate.opsForValue().get(sessionKey(sessionId));
        
        if (session != null) {
            redisTemplate.delete(sessionKey(sessionId));
            redisTemplate.opsForSet().remove(userSessionsKey(session.getUserId()), sessionId);
            
            auditService.logSessionTerminated(session.getUserId(), sessionId, "User logout");
        }
    }
    
    /**
     * Get all active sessions for user
     */
    public List<Session> getActiveSessions(Long userId) {
        Set<Object> sessionIds = redisTemplate.opsForSet().members(userSessionsKey(userId));
        
        if (sessionIds == null || sessionIds.isEmpty()) {
            return List.of();
        }
        
        return sessionIds.stream()
            .map(id -> (Session) redisTemplate.opsForValue().get(sessionKey((String) id)))
            .filter(Objects::nonNull)
            .filter(session -> !session.isExpired())
            .collect(Collectors.toList());
    }
    
    private String sessionKey(String sessionId) {
        return "session:" + sessionId;
    }
    
    private String userSessionsKey(Long userId) {
        return "user:sessions:" + userId;
    }
}
```

---

## 7. Security Monitoring & Audit

### 7.1 Authentication Audit Events

| **Event** | **Severity** | **Details Logged** | **Alert** |
|-----------|--------------|-------------------|-----------|
| `LOGIN_SUCCESS` | Info | User ID, IP, Device, Time | No |
| `LOGIN_FAILED` | Warning | Username, IP, Reason | After 5 failures |
| `MFA_SUCCESS` | Info | User ID, Method | No |
| `MFA_FAILED` | Warning | User ID, Method, Reason | After 3 failures |
| `TOKEN_ISSUED` | Info | User ID, Token ID, Expiry | No |
| `TOKEN_REVOKED` | Info | User ID, Token ID, Reason | No |
| `SESSION_CREATED` | Info | User ID, Session ID, Device | No |
| `SESSION_TERMINATED` | Info | User ID, Session ID, Reason | No |
| `PERMISSION_DENIED` | Warning | User ID, Resource, Action | Yes (if repeated) |
| `PRIVILEGE_ESCALATION` | Critical | User ID, From Role, To Role | Always |
| Row changes (`INSERT`/`UPDATE`/`DELETE`, table triggers) | Info | Actor = access token subject bound per read-write transaction (`app.current_user_id`), correlation id, old and new values; readable per award by `audit:read` (`GET /awards/{id}/audit-trail`, CSV export `…/audit-trail/export` audited as `AUDIT_EXPORT`, Feature 2.2) | No |
| `UNIT_REMINDED` | Info | Sender, department, recipient ID and year (`POST /analytics/units/{id}/reminders`, 9.4.5); the newest row within `app.reminders.unit-interval` refuses the next reminder | No |
| `ANALYTICS_EXPORTED` | Info | User ID, unit, format, period and compared years, language, number of people named (`GET /analytics/units/{id}/export`, 5.2.3); for the own CV export the format, language and award count (`GET /users/me/awards/cv`, 9.4.4) | No |

### 7.2 Audit Implementation

```java
// Security Audit Service
@Service
public class SecurityAuditService {
    
    private final AuditLogRepository auditLogRepository;
    private final AlertService alertService;
    
    @Async
    public void logAuthenticationEvent(AuthenticationEvent event) {
        AuditLog log = AuditLog.builder()
            .userId(event.getUserId())
            .actionType(event.getEventType().name())
            .entityType("AUTHENTICATION")
            .ipAddress(event.getIpAddress())
            .userAgent(event.getUserAgent())
            .correlationId(event.getCorrelationId())
            .newValues(Map.of(
                "success", event.isSuccess(),
                "reason", event.getReason(),
                "method", event.getMethod()
            ))
            .createdAt(Instant.now())
            .build();
        
        auditLogRepository.save(log);
        
        // Check for alerting conditions
        checkAlertConditions(event);
    }
    
    private void checkAlertConditions(AuthenticationEvent event) {
        if (!event.isSuccess()) {
            // Count recent failures
            long recentFailures = countRecentFailures(event.getIpAddress(), Duration.ofMinutes(5));
            
            if (recentFailures >= 5) {
                alertService.sendSecurityAlert(
                    AlertSeverity.HIGH,
                    "Multiple authentication failures from IP: " + event.getIpAddress(),
                    Map.of("ip", event.getIpAddress(), "failures", recentFailures)
                );
            }
        }
    }
    
    @Async
    public void logAccessDecision(AccessDecisionEvent event) {
        AuditLog log = AuditLog.builder()
            .userId(event.getUserId())
            .actionType(event.isPermitted() ? "ACCESS_GRANTED" : "ACCESS_DENIED")
            .entityType(event.getResourceType())
            .entityId(event.getResourceId())
            .newValues(Map.of(
                "action", event.getAction(),
                "decision", event.isPermitted() ? "PERMIT" : "DENY",
                "policy", event.getAppliedPolicy()
            ))
            .createdAt(Instant.now())
            .build();
        
        auditLogRepository.save(log);
        
        if (!event.isPermitted()) {
            checkAccessDenialPattern(event);
        }
    }
}
```

---

## 8. Implementation Checklist

### 8.1 Authentication Checklist

| **Component** | **Status** | **Notes** |
|---------------|------------|-----------|
| OAuth2 Authorization Server | ✅ Designed | Spring Authorization Server |
| JWT Token Generation | ✅ Designed | RS256 signing |
| Refresh Token Rotation | ✅ Designed | Redis-backed |
| Token Blacklisting | ✅ Designed | Redis TTL-based |
| TOTP MFA | ✅ Designed | Google Authenticator compatible |
| SMS MFA | ✅ Designed | Fallback option |
| WebAuthn/FIDO2 | ✅ Designed | Hardware key support |
| Session Management | ✅ Designed | Redis-backed, concurrent limits |

### 8.2 Authorization Checklist

| **Component** | **Status** | **Notes** |
|---------------|------------|-----------|
| RBAC Implementation | ✅ Designed | 7 roles defined |
| Permission Matrix | ✅ Designed | 15+ permissions |
| Method Security | ✅ Designed | @PreAuthorize |
| ABAC Policy Engine | ✅ Designed | Organizational scope |
| Resource-Level Security | ✅ Designed | Owner/scope checks |
| Audit Logging | ✅ Designed | All auth events |

---

## 9. Implementation Addendum (September 2026)

The first increment (Feature 1.1) settled the following points where the implementation differs from the
design above. The design sections stay as the reference for the reasoning; this section records what runs.

| **Topic** | **Design above** | **Implemented** | **Why** |
|-----------|------------------|-----------------|---------|
| Browser client | Confidential client with `CLIENT_SECRET_BASIC` (§1.4) | Public client `award-web`: authorization code + PKCE (S256), no secret, consent screen disabled | A single-page application cannot keep a secret |
| Login page | Not specified | Served by the authorization server at `/login` (Ukrainian by default, English via `?lang=en` or browser preference, choice kept in a cookie); registration, password reset and profile pages live in the Angular app | The authorization code flow requires credentials to be posted to the server |
| Refresh token | HttpOnly cookie (§1.2) | Returned in the token response and kept by the SPA in session storage; single use with rotation. Presenting a rotated token again revokes the whole authorization (`RefreshTokenReuseGuard`, rotated-token hashes kept in Redis for the token lifetime) | OAuth 2.1 allows refresh tokens for public clients when they are one-time use; session storage survives a page reload without exposing the token to other tabs or sites |
| Token storage | Redis for active tokens and blacklist (§5.1) | Authorizations, registered clients and consents in PostgreSQL (`oauth2_*` tables, JDBC services); Redis holds only short-lived counters and rotated-token markers | Durable, standard persistence of the library; Redis for what expires |
| Access-token claims | §1.3 | `sub` (user id), `email`, `name`, `roles`, `permissions`, `org_id` (string), `org_type`; no `mfa_verified` or `session_id` | MFA is deferred; the server session is not exposed to the API |
| Permissions | §3.3 matrix | Same matrix, resolved from current role assignments at token issue time (`RolePermissions`); not stored per user | Roles are the source of truth, permissions derive from them |
| Account status at login | Not specified | `PENDING`, `INACTIVE`, `SUSPENDED`, `MEMORIAL`, `DELETED` are refused before the password check with a status-specific message; `RETIRED` may sign in | State machine of the user account |
| Logout | `/logout` | OpenID Connect RP-initiated logout at `/connect/logout` with `id_token_hint`, after revoking the refresh token at `/oauth2/revoke`. The library refuses the `id_token_hint` when a sign-out everywhere deleted its authorization, and when its `sid` names another login session of the same user (it takes the user's most recent session when it issues the token). For such a refusal the browser without a login session is sent to `/login`, and the browser whose session user is the subject of the hint (an id token signed by this server for the web client, checked by signature, issuer, audience and `email`) has that session ended and is sent to `/login`. Every other refusal — no hint, somebody else's hint, a foreign client or redirect address — keeps the 400 answer, so a forged link signs nobody out | Standard endpoints of the library |
| Signing key | Key rotation every 90 days (§5.1) | One RSA key from configuration (`AUTH_JWK_*`); generated at start-up only outside the production profile, which refuses to start without a configured key (the `local` profile keeps the generated key in `~/.award-monitoring/dev-jwk.json`, `AUTH_JWK_DEV_KEY_FILE`, so a restarted development server still accepts its tokens); the browser app answers a 401 with one refresh and a repeat of the request before it signs out; rotation is a deployment procedure, not automated yet | Sufficient for the first increment |
| Access vs id token at the API | Not specified | Access tokens carry `token_use=access`; the resource server accepts only those, validates the issuer and rejects id tokens signed with the same key | An id token is an identity proof for the SPA, not an API credential |
| Refresh while the account is blocked | Not specified | The refresh grant re-reads the account status; `INACTIVE`, `SUSPENDED`, `MEMORIAL`, `DELETED` or a missing account revokes the authorization and answers `invalid_grant`; access tokens already issued stay valid until they expire (≤ 15 min) | Suspension must end the session within one access-token lifetime |
| Status message at login | Not specified | The account status is checked only after the password matched, so a wrong password on a suspended or pending account answers the generic message; unknown error codes render the generic message | No status oracle without credentials |
| Password reset | §6 session invalidation on password change | `POST /api/v1/auth/password-reset/request` answers 202 for every address and emails a 1-hour single-use link to `ACTIVE` accounts only (one per minute per address); `confirm` re-hashes the password, deletes every `oauth2_authorization` row of the principal and expires the principal's login sessions of the authorization server (in-memory `SessionRegistry`; a `ConcurrentSessionFilter` placed ahead of the authorize endpoint invalidates an expired session and replays the request, which then lands on the login page), so refresh stops immediately, a signed-in browser cannot obtain a new code without the new password, and access tokens issued before the reset are refused at once (see "Sign-out everywhere"). The registry lives in the process; a multi-instance deployment needs Spring Session on Redis. Known-address requests do one extra `INSERT` before the 202 — a millisecond-scale timing difference accepted for now | No address oracle; a stolen session must not outlive the reset |
| Sign-in address change | Not specified | `POST /api/v1/users/me/email-change` needs the current password; a wrong one answers 403 and counts as a failed sign-in, and the failure that locks the account also signs it out everywhere (the lock and the revocation survive the refusal). An institutional address that differs from the current one and belongs to no other account gets a 1-hour `EMAIL_CHANGE` link at the new address (one request per account per minute; a new request cancels older links), and the current address is warned with a link to the password reset. A password reset, a "this was not me" revocation and a lockout (from the address dialog or the sign-in form) cancel every pending change, so an owner who recovers the account also stops a hijacker's redirection. The public `POST /api/v1/auth/email-change/confirm` moves the account (unique index on `LOWER(email_address)` backs a race with a new registration: 409, address unchanged), signs the user out everywhere under the old principal name, cancels unused reset links, binds the unused "this was not me" links to the old address and emails the old address naming the new one with one more such link (24 hours); redeeming a bound link moves the account back to the old address, signs out sessions under both names, sends the reset link to the restored address and tells the replaced address; when another account holds the old address by then (a new registration included) nothing is restored and no reset link is sent anywhere, because the current address may be the intruder's, and the refusal is audited for the administrator; a password reset, a second move or the "not me" link of a new device does not cancel bound links. Accepted risk: for 24 hours after a move, whoever reads the old mailbox can move the account back; the replaced address is told at once and the administrator can reverse it (2.1.8 (SCRUM-43)); while the current address is locked the link answers 410 and a new request 423 `account-locked` without checking the password. The answer names the account id, so a browser signed in as somebody else keeps its session. Roles, delegations, awards and devices follow the account because they reference `user_id`. Audited as `EMAIL_CHANGE_REQUESTED` and `EMAIL_CHANGED` (entity type `USER`) | The address is the principal and the recovery channel: re-authentication stops a borrowed session from redirecting the account, the new mailbox proves ownership, and ending every session removes tokens that carry the old name |
| Email verification | Link only | The verification page also requires the registration password; a mismatch answers 403 and keeps the token usable | Prevents a third party from registering a colleague's address and having the colleague activate the attacker's password |
| Brute force | §7.1 alert after 5 failures | Failures counted per address in Redis (15-minute window); the fifth locks the account for 30 minutes (`LockedException` before the password check, so correct credentials do not clear it), audits `ACCOUNT_LOCKED` and emails every current `SYSTEM_ADMIN`. Unknown addresses are locked the same way (no enumeration through the message) but produce no audit row or email. The authentication endpoints (`/oauth2/token`, `/login`, `/api/v1/auth/**`) allow 600 requests per minute per client address (9.1.2; see "Rate limits") (fixed window in Redis, `OPTIONS` preflights excluded, 429 with `Retry-After`); the address is the socket peer, or the `X-Forwarded-For` client when the peer is a trusted proxy (Tomcat remote-IP valve). Redis down: commands are rejected at once, nothing is counted or limited, the one-per-minute email throttles of registration and reset let the request through, an error is logged | Locks and windows survive restarts; login must not depend on Redis |
| New device | `SESSION_CREATED` with device (§7.1) | Every form login is matched against `user_devices` by a SHA-256 fingerprint of the browser family, operating-system family (`uap-java`) and `Accept-Language`; a known device only refreshes `last_used_at` and `last_ip_address`. An unknown one is stored and announced by email (browser, OS, IP, time) with a 24-hour single-use `SECURITY_REVOKE` link to `/security/not-me`. `POST /api/v1/auth/security/revoke` then deletes the user's `oauth2_authorization` rows, expires the login sessions, cancels the user's other unused "not me" links (a link of a new device and a password reset cancel only those not bound to a previous address), forgets all devices, replaces the password hash with a random one (the old password stops working; the account stays `ACTIVE`) and emails a 1-hour reset link; access tokens already issued are refused at once (see "Sign-out everywhere") | Versions change with every browser update, so families keep the fingerprint stable; the token does not name a device, and after a suspected compromise every browser should announce itself again. Device bookkeeping runs in its own transaction and a failure there is logged, never surfaced as a failed login |
| Audit events | §7.1 catalogue | `LOGIN_SUCCESS`, `LOGIN_FAILED` (reason), `ACCOUNT_LOCKED`, `LOGOUT` (session end), `EMAIL_VERIFIED`, `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET`, `SECURITY_REVOKE` (authorizations and devices removed) in `audit_logs` with user id, IP, user agent and the request correlation id (`X-Correlation-Id`); `MFA_*`, `TOKEN_*`, `SESSION_*` are not written (MFA deferred; tokens are the library's rows) | What the thesis scope needs for the security chapter |
| Token values at rest | Redis blacklist (§5.1) | Authorization codes, access, id and refresh token values (and device and user codes) are stored in `oauth2_authorization` as `sha256:` followed by the lower-case hex SHA-256 of the issued value: `HashingAuthorizationService` wraps the library store, hashes values on save (values already carrying the prefix are kept) and hashes a presented value before every lookup. V050 converted the rows written before 9.1.1 in place with the same hash, so sessions survived the upgrade. The one-time email tokens were hashed from the start | A copy of the table yields no usable token; SHA-256 without salt suffices because the values carry high entropy (random codes and refresh tokens, signed JWTs) (9.1.1) |
| Sign-out everywhere | Redis blacklist of access tokens (§5.1) | A password reset, a "this was not me" revocation and an address change write the instant in epoch milliseconds to Redis (`auth:nbf:<user id>`, kept for the access-token lifetime); access tokens carry their issue instant in milliseconds (`iat_ms`, since `iat` has second precision) and the resource server refuses any token not issued later than that instant (a token without `iat_ms` is refused within the whole second), so a sign-in right after the revocation works, so already issued tokens stop working at once instead of within 15 minutes; the key is written after the revoking transaction commits and lives for the token lifetime plus the 60-second `exp` leeway. Role and delegation revocation (Feature 1.2) write the same key. Without Redis the check is skipped and logged: the revocation still deletes the authorizations, so no new token is issued, but access tokens already issued stay usable until they expire (at most 15 minutes), the same window as for suspension. Tokens are otherwise stateless: no per-token blacklist | One `GET` per API call is cheap and only the user's own tokens are affected; a blacklist of individual tokens would not cover tokens the server cannot enumerate. A PostgreSQL fallback would add a query to every request to close a window that exists only during a Redis outage |
| Password policy | §2 (length, breach list) | 10–72 bytes, not in the common-password list, and the new password must differ from the current one at reset (`password-same-as-current`); no password history is stored. A refused reset leaves the link usable, so a link holder could test candidate passwords against the current one within the request limit; accepted, the link is single-use, short-lived and only ever mailed to the account owner | Reusing the just-reset password defeats the reset; a history table keeps old hashes for little gain |
| Login page detours | Not specified | `/` and `/login` opened by a signed-in browser redirect to the application; a sign-in without a pending authorization request lands on the application; a login form posted with a stale CSRF token (server restart, session expiry) returns to the form with "the page has expired"; 403 and server errors render a branded page with a link to the application | The authorization server is reachable directly and should never dead-end in a 404 or a default error page |
| Organisation scope | ABAC policy engine with department/faculty attributes (§4) | Every role assignment is scoped to an organisation; the access token carries `role_scopes` (`ROLE:orgId`) and the resource server keeps the organisation tree in memory (reloaded on a timer and after changes). `@PreAuthorize` expressions ask `@access.require(permission…)`, `@access.inScope(orgId)`, `@access.below(role)` and `@access.canManage(role, orgId)`, and services ask `canReadAwards(orgId)`; the line of authority is `EMPLOYEE < FACULTY_SECRETARY < DEAN < RECTOR_SECRETARY < RECTOR`, `SYSTEM_ADMIN` is above everything and alone grants system roles, `GDPR_OFFICER` grants nothing. `user:read:scope` and `user:manage:scope` complete the matrix for the four approval roles; the directory is limited to the scopes of roles that grant `user:read:scope`, so an `EMPLOYEE` role elsewhere does not widen it. Calendar days are Kyiv days (application clock) | No consumer needs risk or time-of-day conditions before Epic 4; one map lookup per check and a small token beat a policy engine and per-request queries |
| Role assignment | Not specified | `POST /api/v1/users/{id}/roles` and `DELETE /api/v1/users/{id}/roles/{roleId}` need `user:manage` (anything, anywhere) or `user:manage:scope` (a role the caller's own role grants, in an organisation inside that role's subtree: the faculty secretary and the rector's secretary grant `EMPLOYEE`, the dean `FACULTY_SECRETARY` and `EMPLOYEE`, the rector `RECTOR_SECRETARY` and `DEAN`; 2.1.8 (SCRUM-43), `RoleLevels`); the organisation must fit the role's level of the tree. Revocation never deletes: `valid_to` becomes yesterday and the former holder is signed out everywhere, so lost authority stops applying at once, while a grant reaches the token with the next silent refresh. Nobody may take back their own last role above `EMPLOYEE`, and the last current `SYSTEM_ADMIN` or `GDPR_OFFICER` on an active account cannot be taken back at all (409 `role-last-holder`; the revocation waits on the erasure advisory lock, 1.2.6). Both write `ROLE_ASSIGNED`/`ROLE_REVOKED` to `audit_logs` (entity type `AUTHORIZATION`, in the same transaction as the change) and email the person whose authority changed | The rule reconciles US-002, the RBAC matrix and §3.3 without an approval workflow; keeping the history makes "who could approve this in March" answerable in Epic 4 |
| Membership confirmation | Not specified | Self-registration grants no role: an `@chnu.edu.ua` address proves employment at the university, not membership of the department the person picked, so the first role is granted by somebody who may manage that department. `GET /users/me` reports `membershipConfirmed`; until it is true the token carries no roles or permissions and the app shows a banner. The answer comes from a `MembershipConfirmation` strategy whose only implementation defers to a person — the seam for a future LDAP or HR lookup. The same request moves a user who has already held a role to another department only when it names the department they are moved from (`fromOrganizationId`), so a stale confirmation answers 409 instead of undoing a correction; the move takes back delegations received for organisations in which the user no longer holds any current role (the rule that made them eligible). Every path that ends delegations locks their rows before it signs anybody out, and creating a delegation locks the delegate's row, so a move, a revocation and a new delegation for the same person never interleave. Deleted accounts, like unverified ones, are neither listed nor readable by id. A `PENDING` account whose newest verification link has expired is replaced by the next registration for that address | Without it anybody with a university address could act as a member of any department |
| Approval delegation | Not specified | An approval role (`FACULTY_SECRETARY`, `DEAN`, `RECTOR_SECRETARY`, `RECTOR`) is lent to a colleague for at most 90 days through `POST /api/v1/delegations`; `role_delegations` keeps it out of the role history. The delegate's access token gains `delegations` (`ROLE:orgId:delegatorId`), the matching `role_scopes` entry and the role's `award:read:*` and `award:approve:*` permissions only. Because a borrowed role must not confer authority over people, the token also carries `held_scopes` — the scopes of the roles the person holds in their own right — and `@access.canManage`, `@access.below` and the directory scope read those, while `@access.inScope` accepts borrowed ones; a delegate can therefore approve inside the organisation but neither manage its users nor lend the role on, and receiving a delegation of a role one already holds does not take the held one away. A delegation is only read into a token while its delegator still holds the lent role, so it never outlives the authority it came from. The delegation expires by calendar date without any job; `DELETE /api/v1/delegations/{id}` by the delegator, `user:manage` or anybody who could take the delegator's role back sets `revoked_at` and signs the delegate out everywhere, while anybody else is answered 404 so the endpoint reveals neither the delegation nor its state, and revoking the underlying role takes back what it had lent in the same transaction. Both write `DELEGATION_CREATED`/`DELEGATION_REVOKED` to `audit_logs` and email the delegate (and the delegator when somebody else ended it) | US-002 asks for temporary authority within a date range; keeping it outside `user_roles` keeps the role history honest and makes the "delegated by" stamp traceable: since Feature 4.1.2 a decision taken under a delegated role stores the delegator in `review_decisions.delegator_id` (a role also held in the reviewer's own right wins), and the status timeline shows «<delegate> (за дорученням <delegator>)» |
| Award access (Epic 2) | `AwardSecurityService` with `@PostAuthorize` (§3.4) | Controllers gate on permissions only: `@access.require('award:create')`, `'award:update:own'`, `'award:read:own'` (held by every role) and `'audit:read'`. The service decides readability (`AwardOwnership.isReadable`): the owner always reads the award, drafts included; anybody else reads a submitted award only when its `organization_id` is covered by a role granting `award:read:department`, `award:read:faculty` or `award:read:all` (held or delegated), or the token carries `award:read:all`. An unreadable award answers 404, never 403. Editing, submitting and deleting need an own draft: another person's award answers 404, an own submitted one 409 `award-not-editable`. The same rule covers the status, versions and audit-trail endpoints | A 404 does not confirm foreign ids; the award keeps the organisation of its submission, so scoped reads do not follow a later transfer of the owner |
| Denied requests | Not specified | Every refusal of a signed-in caller — request rules and method security — is published as an authorization event and written to `audit_logs` as `ACCESS_DENIED` (entity type `AUTHORIZATION`, own transaction, failure logged rather than surfaced) with method, path, the missing permission, authority or scope, IP and correlation id; the 403 body is `urn:awards:problem:access-denied` with the same detail. A directory lookup outside the caller's scope answers 404 so foreign ids are not confirmed | One listener covers endpoints added later; a typed body lets the browser app explain the refusal |
| Approval workflow (Epic 4) | `award:approve:level1`…`final` gate the levels (§3) | Review, batch decisions and corrections require `award:approve:level1` (`AwardPermissionConstants.CAN_REVIEW`); the review period is read with `award:approve:level1` or `system:configure`; recipient units need only a signed-in caller, and `/achievements` has no method rule beyond `anyRequest().authenticated()`. The level of a request is enforced by `ReviewerRule` from the caller's role and delegation scopes (own or lower level; owner and submitter excluded), not by `level2`, `level3` or `final`, which stay informational. A request outside the caller's scope answers 404, never 403; take-over of a colleague's claim is allowed only from a higher level | One rule for who may review keeps queue, claim, decision, batch and correction consistent, and hiding foreign requests avoids confirming that they exist |
| Document reading (Epic 3) | Not specified | The reading of a document (`GET /documents/{id}/extraction`) and the document check of an award (`GET /awards/{id}/document-check`) are gated on `award:read:own` and follow the award read rule (404 for an unreadable award). `PUT /documents/{id}/field-flags` is gated on `award:read:own` too; the service then applies `ReviewerRule` to the award's open request and answers 403 to a reader who may not decide it (the award is readable, so a 404 would hide nothing), 409 `request-closed` or `request-claimed`. `GET /ocr/thresholds/bound` needs `award:approve:level1` (`CAN_REVIEW`), `GET /ocr/thresholds` `system:configure`. The OCR engine has no endpoint reachable from outside: it listens only on the internal network `ocr-net` (ADR-025) | The reading is part of the award, so its readers are the award's readers; marks are labels of the field model and must come only from someone who may decide the award |
| Public API (Feature 4.3) | `/api/public/**` permitted inside the API chain (§1.5) | `GET /api/v1/public/**` has a filter chain of its own (`PublicApiSecurityConfig`, ordered before the API chain): every request is permitted and no resource server is configured, so a bearer token, valid, expired or malformed, is never read and the request is answered as anonymous; other methods on the path fall through to the API chain. Each address may send `app.auth.protection.public-requests-per-minute` requests a minute (default 120, `PUBLIC_RATE_LIMIT_PER_MINUTE`), counted in Redis under `public:rate:` apart from the budget of the authentication endpoints; beyond it 429 `too-many-requests` with `Retry-After`. Answers carry `Cache-Control: no-store`. Without Redis the limit is not applied (fail-open, logged). The browser app fetches the public pages and the organisation list without the session, so a stale token on a public page starts no refresh; `GET /api/v1/organizations` is anonymous too and stays in the API chain; its calls without a bearer token count against the same `public:rate:` budget, calls with one are not counted (4.3.6) | Public pages work without an account, and a stale session must not break them or reach the API chain |
| Rate limits | Not specified | Fixed one-minute windows in Redis (a burst across a window boundary can reach twice the budget), 429 `too-many-requests` with `Retry-After` and the CORS headers, the 429 page for browsers. Per client address: `/login`, `/oauth2/token`, `/api/v1/auth/*` 600 a minute (`app.auth.protection.requests-per-minute`, `AUTH_RATE_LIMIT_PER_MINUTE`, key `auth:rate:`; local profile 1200), `/api/v1/public/**` and anonymous `GET /api/v1/organizations` 120 (`public-requests-per-minute`, `PUBLIC_RATE_LIMIT_PER_MINUTE`, `public:rate:`). Per account: `POST /login` 10 posts a minute naming one `username` (lower-cased, trimmed) from any address (`account-requests-per-minute`, `AUTH_ACCOUNT_RATE_LIMIT_PER_MINUTE`, `auth:account:`; local profile 100), refused before the password is checked, so a refusal is neither a failed sign-in nor a lock. Anyone who knows an address can keep its window full (10 posts a minute) and so hold that account's sign-in form at 429; this is accepted, since five wrong passwords already lock the account for 30 minutes at less cost, and both are visible in `award_rate_limited_total` and the lock audit. Per user, by the `sub` of a validated access token, after the bearer token filter: `/api/v1/**` except `/public/**` and `/auth/**` 600 a minute (`app.rate-limit.api-requests-per-minute`, `API_RATE_LIMIT_PER_MINUTE`, `api:rate:`; local profile 6000); the university report, the unit export, the audit-trail export and the own CV export (9.4.4) 5 a minute together (`export-requests-per-minute`, `EXPORT_RATE_LIMIT_PER_MINUTE`, `export:rate:`), refused before any file is rendered or audit row written; uploads 20 a minute (`APP_DOCUMENTS_UPLOAD_RATE`, `documents:rate:`); `/users/me/export` keeps its own one-a-minute throttle (6.1). Calls without a valid token are not counted per user (401). Every refusal increments `award_rate_limited_total{limit}` (`auth-address`, `auth-account`, `public`, `api-user`, `export`, `upload`) and logs the limit and the path, never the address or the account. Without Redis no limit refuses, and the failure is logged at most once a minute | One shared address (a faculty behind NAT) must not lock out its colleagues, while a script against one account or one expensive endpoint is still stopped |
| People without an account | Not specified | A faculty secretary or dean (own or delegated role) adds a colleague who has not registered through `POST /api/v1/people` (2.5.1): a `users` row with status `UNCLAIMED`, `added_by_id`, a random password hash and no role. Every `/people` endpoint checks the role and the department scope in the service (`RecipientUnits`), answering 403 `access-denied` to other callers and 404 for a person outside the scope. Sign-in with the address answers exactly like a wrong password (`BAD_CREDENTIALS`, counted towards the lock like any other failure), password reset sends nothing (it serves only `ACTIVE` accounts), a role assignment answers 422 `validation-failed` (`userId` `unclaimed`), and reviewer, delegate and ranking queries already require `ACTIVE`. A person whose address is unknown holds `unclaimed-<uuid>@unclaimed.invalid`; `MailDelivery` drops every `*.invalid` recipient. Changes, invitations and removals are audited (`PERSON_ADDED`, `PERSON_CHANGED`, `INVITATION_SENT`, `PERSON_REMOVED`, ids and field names only); removal runs the erasure chain and the audit redaction at once. A registration with the person's address takes over the row (2.5.3): only the password comes from the registration, the name and department stay, the answer equals a new registration and `REGISTRATION_REPLACED` is audited with `claim: true`; the row counts as without an account until the address is verified with that password, which grants `EMPLOYEE` in the prepared department and audits `ACCOUNT_CLAIMED` with the award count. A person who registered separately is joined by `POST /api/v1/people/{id}/link` (2.5.4): the person must be `UNCLAIMED` and in the caller's scope, the account `ACTIVE`; an account without a role gets `EMPLOYEE` through the regular role assignment (its scope and authority checks apply), an account with a role must lie in the caller's faculty; the awards move, the person is scrubbed through the erasure chain and `ACCOUNT_LINKED` is audited | Awards of staff who never register still belong in the record; the person must not gain any access through a row they did not create, and the sign-in answer must not reveal that such a row exists |

---

## Related Documents

- **Phase 10**: [Security Architecture](./SECURITY_ARCHITECTURE.md)
- **Phase 10**: [Threat Model](./THREAT_MODEL.md)
- **Phase 10**: [Privacy by Design](./PRIVACY_BY_DESIGN.md)
- **Phase 7**: [ADR-009 Security Framework](../architecture/adr/ADR-009-Security-Framework.md)
- **Phase 2**: [RBAC Matrix](../stakeholders/RBAC_matrix.md)

---

*Document Version: 1.0*  
*Classification: Internal*  
*Phase: 10 - Security Architecture & Privacy Design*  
*Author: Stefan Kostyk*

