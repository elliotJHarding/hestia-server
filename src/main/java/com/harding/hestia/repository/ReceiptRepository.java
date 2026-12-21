package com.harding.hestia.repository;

import com.harding.hestia.entity.receipt.Receipt;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import com.harding.hestia.entity.user.FamilyGroup;
import java.time.LocalDate;
import java.util.List;

public interface ReceiptRepository extends CrudRepository<Receipt, Long> {

    @Query("""
            from Receipt receipt where (receipt.user = :user or
                receipt.user.familyGroup in (
                    select u.familyGroup from AppUser u where u = :user
                ))
            order by receipt.orderDate desc
            """)
    List<Receipt> findByFamilyGroup(AppUser user);

    @Query("from Receipt receipt where receipt.user.familyGroup = :household and receipt.orderDate >= :since order by receipt.orderDate desc")
    List<Receipt> findAllByHouseholdSince(FamilyGroup household, LocalDate since);
}
