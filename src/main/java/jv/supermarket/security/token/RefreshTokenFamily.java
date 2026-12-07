package jv.supermarket.security.token;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jv.supermarket.user.User;

/**
 * RefreshTokenFamily
 */
@Entity
public class RefreshTokenFamily {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name ="user_id")
    private User owner;

    @OneToMany(mappedBy = "refreshTokenFamily")
    private List<RefreshToken> refreshTokens;

    private Instant createdAt;
    private Instant expiresAt;
    private Instant revokeAt;

    public RefreshTokenFamily(Long id, User owner, List<RefreshToken> refreshTokens, Instant createdAt,
            Instant expiresAt, Instant revokeAt) {
        this.id = id;
        this.owner = owner;
        this.refreshTokens = refreshTokens;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.revokeAt = revokeAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getOwner() {
        return owner;
    }

    public void setOwner(User owner) {
        this.owner = owner;
    }

    public List<RefreshToken> getRefreshTokens() {
        return refreshTokens;
    }

    public void setRefreshTokens(List<RefreshToken> refreshTokens) {
        this.refreshTokens = refreshTokens;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getRevokeAt() {
        return revokeAt;
    }

    public void setRevokeAt(Instant revokeAt) {
        this.revokeAt = revokeAt;
    }

}
