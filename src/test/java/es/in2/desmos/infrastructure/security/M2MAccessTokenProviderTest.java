package es.in2.desmos.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jwt.SignedJWT;
import es.in2.desmos.domain.models.OIDCAccessTokenResponse;
import es.in2.desmos.infrastructure.configs.ApiConfig;
import es.in2.desmos.infrastructure.configs.LearCredentialMachineConfig;
import es.in2.desmos.infrastructure.configs.VerifierConfig;
import es.in2.desmos.infrastructure.configs.properties.SecurityProperties;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.JwtException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.text.ParseException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class M2MAccessTokenProviderTest {

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private ApiConfig apiConfig;

    @Mock
    private LearCredentialMachineConfig learCredentialMachineConfig;

    @Mock
    private VerifierConfig verifierConfig;

    @Mock
    private VerifierService verifierService;

    @InjectMocks
    private M2MAccessTokenProvider m2mAccessTokenProvider;

    @BeforeEach
    void setUp() {
        when(apiConfig.getOrganizationId()).thenReturn("test-client-id");
        when(learCredentialMachineConfig.getClientCredentialsGrantTypeValue()).thenReturn("client_credentials");
        when(learCredentialMachineConfig.getClientAssertionTypeValue()).thenReturn("urn:ietf:params:oauth:client-assertion-type:jwt-bearer");
        when(learCredentialMachineConfig.getLearCredentialMachineInBase64()).thenReturn("ZXlKaGJHY2lPaUpJVXpJMU5pSXNJblI1Y0NJNklrcFhWQ0o5LmV5SnpkV0lpT2lJeE1qTTBOVFkzT0Rrd0lpd2libUZ0WlNJNklrcHZhRzRnUkc5bElpd2lhV0YwSWpveE5URTJNak01TURJeWZRLlNmbEt4d1JKU01lS0tGMlFUNGZ3cE1lSmYzNlBPazZ5SlZfYWRRc3N3NWM=");
    }

    @Test
    void itShouldReturnAccessToken() throws JOSEException {
        String expectedAccessToken = "mocked-access-token";

        when(verifierService.performTokenRequest(any())).thenReturn(Mono.just(new OIDCAccessTokenResponse("", "", "")));
        when(jwtTokenProvider.generateTokenWithPayload(any())).thenReturn("mocked-client-assertion");
        when(verifierService.performTokenRequest(any())).thenReturn(Mono.just(new OIDCAccessTokenResponse(expectedAccessToken, "", "")));
        when(learCredentialMachineConfig.getClientAssertionExpiration()).thenReturn("5");
        when(learCredentialMachineConfig.getClientAssertionExpirationUnitTime()).thenReturn("MINUTES");
        when(verifierConfig.getExternalUrl()).thenReturn("https://test-verifier.com");

        StepVerifier.create(m2mAccessTokenProvider.getM2MAccessToken())
                .assertNext(accessToken -> assertThat(accessToken).isEqualTo(expectedAccessToken))
                .verifyComplete();
    }

    @Test
    void itShouldSendJwtDatesInSeconds() throws ParseException, GeneralSecurityException {
        long before = Instant.now().getEpochSecond();
        Map<String, Object> assertionClaims = requestTokenAndGetClientAssertionClaims();
        long after = Instant.now().getEpochSecond();

        assertDatesInSeconds(assertionClaims, before, after);
        Map<String, Object> vpClaims = vpClaimsOf(assertionClaims);
        assertDatesInSeconds(vpClaims, before, after);
        assertThat(vpClaims).containsEntry("nbf", vpClaims.get("iat"));
    }

    @Test
    void itShouldIdentifyTheNodeWhenTheCredentialHasNoSubClaim() throws ParseException, GeneralSecurityException {
        String header = base64Url("{\"alg\":\"ES256\",\"typ\":\"JWT\"}");
        String payload = base64Url("{\"validUntil\":\"2027-12-17T00:00:00Z\",\"credentialSubject\":{\"mandate\":{\"mandatee\":{\"id\":\"test-client-id\"}}}}");
        String credential = header + "." + payload + "." + base64Url("signature");
        when(learCredentialMachineConfig.getLearCredentialMachineInBase64())
                .thenReturn(Base64.getEncoder().encodeToString(credential.getBytes(StandardCharsets.UTF_8)));

        Map<String, Object> assertionClaims = requestTokenAndGetClientAssertionClaims();

        assertThat(assertionClaims).containsEntry("iss", "test-client-id").containsEntry("sub", "test-client-id");
        Map<String, Object> vpClaims = vpClaimsOf(assertionClaims);
        assertThat(vpClaims).containsEntry("iss", "test-client-id").containsEntry("sub", "test-client-id");
        assertThat(vpClaims.get("vp")).asInstanceOf(InstanceOfAssertFactories.MAP)
                .containsEntry("holder", "test-client-id")
                .containsEntry("verifiableCredential", List.of(credential));
    }

    private Map<String, Object> requestTokenAndGetClientAssertionClaims() throws ParseException, GeneralSecurityException {
        JwtTokenProvider realJwtTokenProvider = new JwtTokenProvider(
                new SecurityProperties("0xd1d346bbb4e3748b370c5985face9a4e5b402dcf41d3f715a455d08144b2327f", ""),
                new ObjectMapper(), verifierService);
        M2MAccessTokenProvider provider = new M2MAccessTokenProvider(
                realJwtTokenProvider, apiConfig, learCredentialMachineConfig, verifierConfig, verifierService);

        when(learCredentialMachineConfig.getClientAssertionExpiration()).thenReturn("2");
        when(learCredentialMachineConfig.getClientAssertionExpirationUnitTime()).thenReturn("MINUTES");
        when(verifierConfig.getExternalUrl()).thenReturn("https://test-verifier.com");
        when(verifierService.performTokenRequest(any()))
                .thenReturn(Mono.just(new OIDCAccessTokenResponse("mocked-access-token", "", "")));

        StepVerifier.create(provider.getM2MAccessToken())
                .expectNext("mocked-access-token")
                .verifyComplete();

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(verifierService).performTokenRequest(body.capture());
        String clientAssertion = Arrays.stream(body.getValue().split("&"))
                .filter(parameter -> parameter.startsWith("client_assertion="))
                .map(parameter -> parameter.substring("client_assertion=".length()))
                .findFirst()
                .orElseThrow();
        return SignedJWT.parse(clientAssertion).getPayload().toJSONObject();
    }

    private static Map<String, Object> vpClaimsOf(Map<String, Object> assertionClaims) throws ParseException {
        String vpToken = new String(
                Base64.getDecoder().decode((String) assertionClaims.get("vp_token")), StandardCharsets.UTF_8);
        return SignedJWT.parse(vpToken).getPayload().toJSONObject();
    }

    private static String base64Url(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertDatesInSeconds(Map<String, Object> claims, long before, long after) {
        long iat = ((Number) claims.get("iat")).longValue();
        long exp = ((Number) claims.get("exp")).longValue();
        assertThat(iat).isBetween(before, after);
        assertThat(exp - iat).isEqualTo(120);
    }

    @Test
    void itShouldHandleErrorWhenSigningThePresentationFails() throws JOSEException {
        when(learCredentialMachineConfig.getClientAssertionExpiration()).thenReturn("5");
        when(learCredentialMachineConfig.getClientAssertionExpirationUnitTime()).thenReturn("MINUTES");
        when(jwtTokenProvider.generateTokenWithPayload(any())).thenThrow(JOSEException.class);

        StepVerifier.create(m2mAccessTokenProvider.getM2MAccessToken())
                .expectErrorMatches(JwtException.class::isInstance)
                .verify();
    }

    @Test
    void itShouldHandleErrorWhenSigningTheClientAssertionFails() throws JOSEException {
        when(learCredentialMachineConfig.getClientAssertionExpiration()).thenReturn("5");
        when(learCredentialMachineConfig.getClientAssertionExpirationUnitTime()).thenReturn("MINUTES");
        when(verifierConfig.getExternalUrl()).thenReturn("https://test-verifier.com");
        when(jwtTokenProvider.generateTokenWithPayload(any()))
                .thenReturn("mocked-client-assertion")
                .thenThrow(JOSEException.class);

        StepVerifier.create(m2mAccessTokenProvider.getM2MAccessToken())
                .expectErrorMatches(JwtException.class::isInstance)
                .verify();
    }
}