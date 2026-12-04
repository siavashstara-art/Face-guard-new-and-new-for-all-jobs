package com.example.afrina.facecard.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BusinessDao {
    @Query("SELECT * FROM fc_businesses ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<BusinessEntity>>

    @Query("SELECT * FROM fc_businesses WHERE id = :businessId LIMIT 1")
    fun observeById(businessId: String): Flow<BusinessEntity?>

    @Query("SELECT * FROM fc_businesses WHERE id = :businessId LIMIT 1")
    suspend fun getById(businessId: String): BusinessEntity?

    @Query("SELECT * FROM fc_businesses WHERE normalizedSignature = :signature LIMIT 1")
    suspend fun getBySignature(signature: String): BusinessEntity?

    @Query("SELECT COUNT(*) FROM fc_businesses")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BusinessEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: BusinessEntity): Long
}

@Dao
interface BusinessPhotoDao {
    @Query("SELECT * FROM fc_business_photos WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<BusinessPhotoEntity>>

    @Query("SELECT * FROM fc_business_photos WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    suspend fun getForBusiness(businessId: String): List<BusinessPhotoEntity>

    @Query("SELECT * FROM fc_business_photos WHERE id = :photoId LIMIT 1")
    suspend fun getById(photoId: String): BusinessPhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BusinessPhotoEntity)

    @Query("DELETE FROM fc_business_photos WHERE id = :photoId AND businessId = :businessId")
    suspend fun deleteById(photoId: String, businessId: String): Int
}

@Dao
interface VisitorVisitDao {
    @Query("SELECT * FROM fc_visitor_visits ORDER BY visitedAtEpochMs DESC")
    fun observeAll(): Flow<List<VisitorVisitEntity>>

    @Query("SELECT * FROM fc_visitor_visits WHERE businessId = :businessId ORDER BY visitedAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<VisitorVisitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: VisitorVisitEntity)
}

@Dao
interface SalonCustomerDao {
    @Query("SELECT * FROM fc_customers WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<SalonCustomerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SalonCustomerEntity)
}

@Dao
interface SalonServiceDao {
    @Query("SELECT * FROM fc_services WHERE businessId = :businessId ORDER BY updatedAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<SalonServiceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SalonServiceEntity)
}

@Dao
interface SalonStaffDao {
    @Query("SELECT * FROM fc_staff WHERE businessId = :businessId ORDER BY updatedAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<SalonStaffEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SalonStaffEntity)
}

@Dao
interface SalonAppointmentDao {
    @Query("SELECT * FROM fc_appointments WHERE businessId = :businessId ORDER BY startEpochMs ASC")
    fun observeForBusiness(businessId: String): Flow<List<SalonAppointmentEntity>>

    @Query("SELECT * FROM fc_appointments WHERE id = :appointmentId LIMIT 1")
    suspend fun getById(appointmentId: String): SalonAppointmentEntity?

    @Query(
        "SELECT COUNT(*) FROM fc_appointments " +
            "WHERE businessId = :businessId AND staffId = :staffId " +
            "AND id != :excludeAppointmentId " +
            "AND status != 'CANCELLED' AND status != 'NO_SHOW' " +
            "AND startEpochMs < :endEpochMs AND endEpochMs > :startEpochMs"
    )
    suspend fun countOverlappingForStaff(
        businessId: String,
        staffId: String,
        startEpochMs: Long,
        endEpochMs: Long,
        excludeAppointmentId: String = "",
    ): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SalonAppointmentEntity)
}

@Dao
interface CommissionSettlementDao {
    @Query("SELECT * FROM fc_commission_settlements WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<CommissionSettlementEntity>>

    @Query("SELECT * FROM fc_commission_settlements WHERE appointmentId = :appointmentId LIMIT 1")
    suspend fun getByAppointmentId(appointmentId: String): CommissionSettlementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CommissionSettlementEntity)
}

@Dao
interface CrmInteractionDao {
    @Query("SELECT * FROM fc_crm_interactions WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<CrmInteractionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CrmInteractionEntity)
}

@Dao
interface OwnershipRequestDao {
    @Query("SELECT * FROM fc_ownership_requests WHERE businessId = :businessId ORDER BY createdAtEpochMs DESC")
    fun observeForBusiness(businessId: String): Flow<List<OwnershipRequestEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: OwnershipRequestEntity)
}
