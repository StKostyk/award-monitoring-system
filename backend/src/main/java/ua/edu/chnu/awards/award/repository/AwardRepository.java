package ua.edu.chnu.awards.award.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardStatus;
import ua.edu.chnu.awards.award.entity.RecognitionLevel;

/**
 * Access to {@link Award} rows.
 */
public interface AwardRepository extends JpaRepository<Award, Long>, JpaSpecificationExecutor<Award> {

    /**
     * An award with what its response shows.
     *
     * @param id the award
     * @return the award, empty when unknown
     */
    @EntityGraph(attributePaths = {"owner", "organization", "category"})
    Optional<Award> findWithDetailsById(Long id);

    /**
     * The award an owner created with a creation key.
     *
     * @param ownerId     the owner
     * @param creationKey the key sent with the creation
     * @return the award id, empty when no award was created with that key
     */
    @Query(value = "select award_id from awards where user_id = :ownerId and creation_key = :creationKey",
        nativeQuery = true)
    Optional<Long> findIdByCreationKey(@Param("ownerId") Long ownerId, @Param("creationKey") UUID creationKey);

    /**
     * Stores the key a draft was created with; a second draft of the same owner with the key is refused by the
     * unique index.
     *
     * @param id          the new draft
     * @param creationKey the key sent with the creation
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "update awards set creation_key = :creationKey where award_id = :id", nativeQuery = true)
    void keepCreationKey(@Param("id") Long id, @Param("creationKey") UUID creationKey);

    /**
     * Hands every award of one owner to another, bumping each version so open forms see the change.
     *
     * @param from the current owner
     * @param to   the new owner
     * @return how many awards moved
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "update awards set user_id = :to, version = version + 1 where user_id = :from", nativeQuery = true)
    int moveOwner(@Param("from") long from, @Param("to") long to);

    /**
     * An award locked for the rest of the transaction, so two submissions of it run one after the other.
     *
     * @param id the award
     * @return the award, empty when unknown
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Award a where a.id = :id")
    Optional<Award> findForUpdate(@Param("id") Long id);

    /**
     * Stores the visibility of an award without touching its version or other columns; the entity maps the column
     * read-only.
     *
     * @param id         the award
     * @param visibility the visibility name
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "update awards set visibility = :visibility where award_id = :id", nativeQuery = true)
    void updateVisibility(@Param("id") long id, @Param("visibility") String visibility);

    /**
     * Sets the word similarity the trigram index uses for the rest of the transaction.
     *
     * @param threshold the lowest similarity, as text
     * @return the threshold set
     */
    @Query(value = "select set_config('pg_trgm.word_similarity_threshold', :threshold, true)", nativeQuery = true)
    String useWordSimilarity(@Param("threshold") String threshold);

    /**
     * A page of awards with what their responses show.
     *
     * @param specification the filter
     * @param pageable      page and order
     * @return the page
     */
    @Override
    @EntityGraph(attributePaths = {"owner", "organization", "category"})
    Page<Award> findAll(Specification<Award> specification, Pageable pageable);

    /**
     * Every award of an owner in every status, with organisation and category loaded.
     *
     * @param ownerId the owner
     * @return awards, newest first
     */
    @EntityGraph(attributePaths = {"organization", "category"})
    List<Award> findByOwnerIdOrderByCreatedAtDescIdDesc(Long ownerId);

    /**
     * How many awards each of the owners has, in every status.
     *
     * @param ownerIds the owners
     * @return one row per owner with awards
     */
    @Query("select a.owner.id as ownerId, count(a) as total from Award a where a.owner.id in :ownerIds"
        + " group by a.owner.id")
    List<OwnerTotal> countByOwners(@Param("ownerIds") Collection<Long> ownerIds);

    /**
     * How many awards the owner has, in every status.
     *
     * @param ownerId the owner
     * @return the award count
     */
    long countByOwnerId(Long ownerId);

    /**
     * Whether the owner has an award outside the status.
     *
     * @param ownerId the owner
     * @param status  the status
     * @return true when at least one award is in another status
     */
    boolean existsByOwnerIdAndStatusNot(Long ownerId, AwardStatus status);

    /**
     * Awards waiting with a proposed category, with their category.
     *
     * @return the awards, oldest first
     */
    @Query("select a from Award a join fetch a.category where a.proposedCategory is not null"
        + " order by a.createdAt, a.id")
    List<Award> findWithProposedCategory();

    /**
     * Ids of the awards waiting with one proposed category at one level.
     *
     * @param name  the proposed name, compared without case and surrounding spaces
     * @param level the level of their current category
     * @return the ids in ascending order
     */
    @Query("select a.id from Award a join a.category c where lower(a.proposedCategory) = lower(trim(:name))"
        + " and c.level = :level order by a.id")
    List<Long> findIdsByProposal(@Param("name") String name, @Param("level") RecognitionLevel level);

    /**
     * Awards locked for update, in id order so that two callers never wait on each other.
     *
     * @param ids the awards
     * @return the awards found, ascending by id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Award a where a.id in :ids order by a.id")
    List<Award> findAllForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * The award count of one owner.
     */
    interface OwnerTotal {

        /**
         * The owner.
         *
         * @return the owner's id
         */
        Long getOwnerId();

        /**
         * The count.
         *
         * @return how many awards the owner has
         */
        long getTotal();
    }
}
