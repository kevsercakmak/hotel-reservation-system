package com.hotel.reservation.repository;

import com.hotel.reservation.entity.Kullanici;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface KullaniciRepository extends JpaRepository<Kullanici, Long> {
    Optional<Kullanici> findByKullaniciAdi(String kullaniciAdi);
    boolean existsByKullaniciAdi(String kullaniciAdi);
    boolean existsByRol(String rol);
    boolean existsByMisafirId(Long misafirId);
    boolean existsByPersonelId(Long personelId);
}