package ua.edu.chnu.awards.award.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ua.edu.chnu.awards.award.entity.AwardCategory;
import ua.edu.chnu.awards.award.entity.RecognitionLevel;

/**
 * Access to {@link AwardCategory} rows.
 */
public interface AwardCategoryRepository extends JpaRepository<AwardCategory, Long> {

    /**
     * Active categories in display order.
     *
     * @return categories ordered by sort order, then English name
     */
    List<AwardCategory> findByActiveTrueOrderBySortOrderAscNameAsc();

    /**
     * The active root category of a recognition level.
     *
     * @param level the level
     * @return the root first in display order, empty when the level has none
     */
    Optional<AwardCategory> findFirstByParentIsNullAndLevelAndActiveTrueOrderBySortOrderAsc(RecognitionLevel level);

    /**
     * Whether a category, active or not, already has this English name.
     *
     * @param name the name
     * @return true when taken
     */
    boolean existsByNameIgnoreCase(String name);

    /**
     * Highest display position under a parent.
     *
     * @param parent the parent category
     * @return the highest sort order of its children, empty when it has none
     */
    @Query("select max(c.sortOrder) from AwardCategory c where c.parent = :parent")
    Optional<Integer> lastSortOrderUnder(@Param("parent") AwardCategory parent);
}
