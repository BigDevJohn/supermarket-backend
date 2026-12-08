package jv.supermarket.security.token;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    @Query("SELECT r FROM RefreshToken r WHERE r.tokenHash = :tokenHash")
    RefreshToken findByTokenHash(@Param("tokenHash") String tokenHash);
}
