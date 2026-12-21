package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.MeterReading;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MeterReadingRepository extends ListCrudRepository<MeterReading, UUID> {

    List<MeterReading> findAllByBillOrderByReadOnDesc(Bill bill);

    Optional<MeterReading> findByIdAndBill(UUID id, Bill bill);

    void deleteAllByBill(Bill bill);
}
