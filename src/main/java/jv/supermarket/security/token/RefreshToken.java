package jv.supermarket.security.token;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String tokenHash;
    private Instant issuedAt;
    private Instant consumedAt;
    private Instant expiresAt;

    @ManyToOne
    @JoinColumn(name = "family_id", referencedColumnName = "id")
    private RefreshTokenFamily refreshTokenFamily;

    public RefreshToken(Long id, String tokenHash, Instant issuedAt, Instant consumedAt, Instant expiresAt) {
        this.id = id;
        this.tokenHash = tokenHash;
        this.issuedAt = issuedAt;
        this.consumedAt = consumedAt;
        this.expiresAt = expiresAt;
    }

    public RefreshToken() {
        //TODO Auto-generated constructor stub
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public void setIssuedAt(Instant issuedAt) {
        this.issuedAt = issuedAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(Instant consumedAt) {
        this.consumedAt = consumedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public RefreshTokenFamily getRefreshTokenFamily() {
        return refreshTokenFamily;
    }

    public void setRefreshTokenFamily(RefreshTokenFamily refreshTokenFamily) {
        this.refreshTokenFamily = refreshTokenFamily;
    }

}
