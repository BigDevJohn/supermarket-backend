package jv.supermarket.auth;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.ActiveProfiles;

import jv.supermarket.security.token.RefreshToken;
import jv.supermarket.security.token.RefreshTokenFamily;
import jv.supermarket.security.token.RefreshTokenFamilyRepository;
import jv.supermarket.security.token.RefreshTokenRepository;
import jv.supermarket.user.User;
import jv.supermarket.user.UserService;

@ActiveProfiles("test")
@SpringBootTest
@Transactional
public class RefreshTokenTests {

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RefreshTokenFamilyRepository refreshTokenFamilyRepository;

    @Autowired
    private UserService userService;

    private RefreshTokenFamily createRefreshTokenFamily(User user) {
        RefreshTokenFamily refreshTokenFamily = new RefreshTokenFamily();

        refreshTokenFamily.setCreatedAt(Instant.now());
        refreshTokenFamily.setExpiresAt(Instant.now().plus(Duration.ofDays(3)));
        refreshTokenFamily.setOwner(user);
        return refreshTokenFamilyRepository.save(refreshTokenFamily);
    }

    @Test
    void testCreateRefreshTokenFamily() {
        User user = userService.getByEmail("customer@supermarket.local");
        RefreshTokenFamily savedFamily = createRefreshTokenFamily(user);
        RefreshTokenFamily persistedFamily = refreshTokenFamilyRepository.findById(savedFamily.getId()).orElseThrow();

        assertNotNull(persistedFamily.getId());
        assertEquals(user.getId(), persistedFamily.getOwner().getId());
        assertNotNull(persistedFamily.getCreatedAt());
        assertNotNull(persistedFamily.getExpiresAt());
        assertNull(persistedFamily.getRevokedAt());
    }
    
    @Test
    void testCreateRefreshToken() {
        User user = userService.getByEmail("customer@supermarket.local");
        RefreshTokenFamily refreshTokenFamily = createRefreshTokenFamily(user);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setTokenHash("sample-token-hash");
        refreshToken.setIssuedAt(Instant.now());
        refreshToken.setExpiresAt(Instant.now().plus(Duration.ofDays(3)));
        refreshToken.setRefreshTokenFamily(refreshTokenFamily);
        refreshTokenRepository.save(refreshToken);

        RefreshToken persistedToken = refreshTokenRepository.findByTokenHash("sample-token-hash");
        assertNotNull(persistedToken);
        assertNotNull(persistedToken.getId());
        assertEquals("sample-token-hash", persistedToken.getTokenHash());
        assertEquals(refreshTokenFamily.getId(), persistedToken.getRefreshTokenFamily().getId());
        assertEquals(user.getId(), persistedToken.getRefreshTokenFamily().getOwner().getId());
        assertNull(persistedToken.getConsumedAt());
    }
}
