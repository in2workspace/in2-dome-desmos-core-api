package es.in2.desmos.infrastructure.configs;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import es.in2.desmos.infrastructure.configs.properties.SecurityProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@Configuration
@RequiredArgsConstructor
public class LearCredentialMachineConfig {
    private static final String CLIENT_CREDENTIALS_GRANT_TYPE_VALUE = "client_credentials";
    private static final String CLIENT_ASSERTION_TYPE_VALUE = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";
    private static final String CLIENT_ASSERTION_EXPIRATION = "2";
    private static final String CLIENT_ASSERTION_EXPIRATION_UNIT_TIME = "MINUTES";
    private static final Duration EXPIRATION_WARNING_PERIOD = Duration.ofDays(30);

    private final SecurityProperties securityProperties;

    public String getClientCredentialsGrantTypeValue() {
        return CLIENT_CREDENTIALS_GRANT_TYPE_VALUE;
    }

    public String getClientAssertionTypeValue() {
        return CLIENT_ASSERTION_TYPE_VALUE;
    }

    public String getClientAssertionExpiration() {
        return CLIENT_ASSERTION_EXPIRATION;
    }

    public String getClientAssertionExpirationUnitTime() {
        return CLIENT_ASSERTION_EXPIRATION_UNIT_TIME;
    }

    public String getLearCredentialMachineInBase64() {
        return securityProperties.learCredentialMachineInBase64();
    }

    /**
     * Expiration of the LEARCredentialMachine, read from its JWT without verifying it: the credential's validUntil /
     * expirationDate, which is the date the Verifier checks, or, failing that, the "exp" claim of the JWT. The two can
     * differ. Only meant for logging.
     */
    public Optional<Instant> getLearCredentialMachineExpiration() {
        String credentialBase64 = getLearCredentialMachineInBase64();
        if (credentialBase64 == null || credentialBase64.isBlank()) {
            return Optional.empty();
        }
        try {
            String credentialJwt = new String(Base64.getDecoder().decode(credentialBase64), StandardCharsets.UTF_8);
            JWTClaimsSet claims = SignedJWT.parse(credentialJwt).getJWTClaimsSet();
            // Without the "vc" wrapper, the credential is the payload itself
            Map<String, Object> vc = claims.getJSONObjectClaim("vc");
            Map<String, Object> credential = vc != null ? vc : claims.getClaims();
            Object validUntil = credential.getOrDefault("validUntil", credential.get("expirationDate"));
            if (validUntil != null) {
                return Optional.of(Instant.parse(validUntil.toString()));
            }
            return claims.getExpirationTime() != null
                    ? Optional.of(claims.getExpirationTime().toInstant())
                    : Optional.empty();
        } catch (IllegalArgumentException | ParseException | DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /**
     * Text to log as a warning when the LEARCredentialMachine has expired or has less than 30 days left.
     */
    public Optional<String> getLearCredentialMachineExpirationWarning(Instant now) {
        return getLearCredentialMachineExpiration()
                .filter(expiration -> expiration.isBefore(now.plus(EXPIRATION_WARNING_PERIOD)))
                .map(expiration -> expiration.isAfter(now)
                        ? "LEARCredentialMachine expires in " + Duration.between(now, expiration).toDays()
                            + " days (" + expiration + "): renew it"
                        : "LEARCredentialMachine expired on " + expiration
                            + ": the Verifier refuses the token requests of this node");
    }
}
