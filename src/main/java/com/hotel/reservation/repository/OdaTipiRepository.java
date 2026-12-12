package com.hotel.reservation.repository;

import com.hotel.reservation.entity.OdaTipi;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OdaTipiRepository extends JpaRepository<OdaTipi, Long> {
}
