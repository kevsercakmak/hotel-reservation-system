package com.hotel.reservation.repository;

import com.hotel.reservation.entity.Degerlendirme;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface DegerlendirmeRepository extends JpaRepository<Degerlendirme, Long> {
    List<Degerlendirme> findAllByOrderByTarihDesc();
}
