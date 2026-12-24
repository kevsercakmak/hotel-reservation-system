package com.hotel.reservation.repository;

import com.hotel.reservation.entity.Kullanici;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface KullaniciDeposu extends JpaRepository<Kullanici, Long> {
    @EntityGraph(attributePaths = {"personel", "misafir"})
    Optional<Kullanici> findByKullaniciAdi(String kullaniciAdi);
    boolean existsByKullaniciAdi(String kullaniciAdi);
    boolean existsByRol(String rol);
    boolean existsByMisafirId(Long misafirId);
    boolean existsByPersonelId(Long personelId);
}