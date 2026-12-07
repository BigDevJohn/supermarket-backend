package jv.supermarket.security.token;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamily, Long> {
    RefreshTokenFamily findByOwnerId(Long ownerId);
    
}
