package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface TodoRepository extends ListCrudRepository<Todo, UUID> {

    List<Todo> findAllByHousehold(FamilyGroup household);

    Optional<Todo> findByIdAndHousehold(UUID id, FamilyGroup household);

    /** The policies with an open PAYMENT todo: their payment failed, and nobody has paid yet. */
    @Query("select distinct t.policy.id from Todo t where t.household = ?1 and t.policy is not null "
            + "and t.kind = com.harding.hestia.entity.area.TodoKind.PAYMENT and t.closedOn is null")
    Set<UUID> findUnpaidPolicyIds(FamilyGroup household);

    /** The bills with an open PAYMENT todo: their payment failed, and nobody has paid yet. */
    @Query("select distinct t.bill.id from Todo t where t.household = ?1 and t.bill is not null "
            + "and t.kind = com.harding.hestia.entity.area.TodoKind.PAYMENT and t.closedOn is null")
    Set<UUID> findUnpaidBillIds(FamilyGroup household);

    /** The members with an open todo that their phone was not told about yet. */
    @Query("select distinct member from Todo t join t.memberToTell member where t.closedOn is null")
    List<AppUser> findMembersToTell();

    List<Todo> findAllByHouseholdAndMemberToTellAndClosedOnIsNull(FamilyGroup household, AppUser member);

    void deleteAllByVehicle(Vehicle vehicle);

    void deleteAllByPolicy(InsurancePolicy policy);

    void deleteAllByHouseItem(HouseItem houseItem);

    void deleteAllByBill(Bill bill);

    void deleteAllByTrip(Trip trip);
}
