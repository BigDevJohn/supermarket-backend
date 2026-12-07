package jv.supermarket.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.auth0.jwt.JWT;
import com.auth0.jwt.interfaces.DecodedJWT;

import jv.supermarket.security.token.TokenService;
import jv.supermarket.user.User;

@ActiveProfiles("test")
@SpringBootTest
public class TokenServiceTests {

    @Autowired
    private TokenService tokenService;

    @Test
    void testGenerateToken() {
        User user = new User("Cliente", "cliente@email.com", "encoded-password");

        Instant beforeGeneration = Instant.now();

        String token = tokenService.generateToken(user);

        Instant afterGeneration = Instant.now();

        DecodedJWT decodedJWT = JWT.decode(token);

        Instant tokenExpiration = decodedJWT.getExpiresAtAsInstant();

        assertTrue(tokenExpiration.isAfter(
                beforeGeneration.plus(Duration.ofMinutes(15)).minusSeconds(1)));

        assertTrue(tokenExpiration.isBefore(
                afterGeneration.plus(Duration.ofMinutes(15)).plusSeconds(1)));

        assertEquals(decodedJWT.getSubject(), user.getEmail());
        assertEquals(decodedJWT.getIssuer(), "Supermarket API");
    }
}