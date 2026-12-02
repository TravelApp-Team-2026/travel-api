package pl.travelapi.statistics.infrastructure;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import pl.travelapi.statistics.domain.ModeDistance;
import pl.travelapi.statistics.domain.TripTotals;
import pl.travelapi.trip.domain.Trip;

/**
 * Travel statistics aggregated in the database. Each query reads one level of data (trips, legs or stops),
 * so no value is counted twice by a join. The {@code ...Between} variants take only trips with
 * {@code from <= startDate < to}; a range (not a year function) lets the database use its index.
 */
public interface StatisticsRepository extends Repository<Trip, Long> {

	@Query("""
			select new pl.travelapi.statistics.domain.TripTotals(count(t), sum(t.totalDistanceKm))
			from Trip t
			where t.user.id = :userId
			""")
	TripTotals totals(@Param("userId") Long userId);

	@Query("""
			select new pl.travelapi.statistics.domain.TripTotals(count(t), sum(t.totalDistanceKm))
			from Trip t
			where t.user.id = :userId and t.startDate >= :from and t.startDate < :to
			""")
	TripTotals totalsBetween(@Param("userId") Long userId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);

	/** Only modes that were used; a leg belongs to exactly one trip, so the join does not repeat legs. */
	@Query("""
			select new pl.travelapi.statistics.domain.ModeDistance(s.transportMode, sum(s.distanceKm))
			from TripSegment s join s.trip t
			where t.user.id = :userId
			group by s.transportMode
			""")
	List<ModeDistance> distanceByMode(@Param("userId") Long userId);

	@Query("""
			select new pl.travelapi.statistics.domain.ModeDistance(s.transportMode, sum(s.distanceKm))
			from TripSegment s join s.trip t
			where t.user.id = :userId and t.startDate >= :from and t.startDate < :to
			group by s.transportMode
			""")
	List<ModeDistance> distanceByModeBetween(@Param("userId") Long userId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);

	/**
	 * Different visited places: a place is the pair (name ignoring case and surrounding spaces, country code).
	 * The country code always has exactly 2 letters, so joining it with the name needs no separator.
	 */
	@Query("""
			select count(distinct concat(w.countryCode, lower(trim(w.placeName))))
			from Waypoint w join w.trip t
			where t.user.id = :userId
			""")
	long visitedPlacesCount(@Param("userId") Long userId);

	@Query("""
			select count(distinct concat(w.countryCode, lower(trim(w.placeName))))
			from Waypoint w join w.trip t
			where t.user.id = :userId and t.startDate >= :from and t.startDate < :to
			""")
	long visitedPlacesCountBetween(@Param("userId") Long userId, @Param("from") LocalDate from,
			@Param("to") LocalDate to);

	/** Years in which the user's trips start, newest first. */
	@Query("""
			select distinct year(t.startDate)
			from Trip t
			where t.user.id = :userId
			order by year(t.startDate) desc
			""")
	List<Integer> tripYears(@Param("userId") Long userId);
}
