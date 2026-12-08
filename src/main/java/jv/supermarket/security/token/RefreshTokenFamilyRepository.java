package jv.supermarket.security.token;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamily, Long> {

    @Query("SELECT r FROM RefreshTokenFamily r WHERE r.owner.id = :ownerId AND r.revokedAt IS NULL")
    RefreshTokenFamily findByOwnerId(@Param("ownerId") Long ownerId);

}
