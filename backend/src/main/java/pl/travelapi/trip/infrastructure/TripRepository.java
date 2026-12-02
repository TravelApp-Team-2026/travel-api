package pl.travelapi.trip.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.travelapi.trip.domain.Trip;
import pl.travelapi.trip.domain.TripSummary;

public interface TripRepository extends JpaRepository<Trip, Long> {

	Optional<Trip> findByIdAndUserId(Long id, Long userId);

	/** Newest first; the id breaks ties between trips that start on the same day. */
	@Query("""
			select new pl.travelapi.trip.domain.TripSummary(
				t.id, t.title, t.startDate, t.endDate, size(t.waypoints), t.totalDistanceKm)
			from Trip t
			where t.user.id = :userId
			order by t.startDate desc, t.id desc
			""")
	List<TripSummary> findSummariesByUserId(@Param("userId") Long userId);

	/**
	 * First half of the map load: the user's trips with their stops, newest first. Legs are loaded by
	 * {@link #findWithSegmentsByUserId}; one query cannot fetch both lists.
	 */
	@Query("""
			select t from Trip t
			left join fetch t.waypoints
			where t.user.id = :userId
			order by t.startDate desc, t.id desc
			""")
	List<Trip> findWithWaypointsByUserId(@Param("userId") Long userId);

	/**
	 * Second half of the map load. The returned trips are the same managed instances as in the first query,
	 * so their legs are initialized as a side effect; call it in the same transaction.
	 */
	@Query("""
			select t from Trip t
			left join fetch t.segments
			where t.user.id = :userId
			""")
	List<Trip> findWithSegmentsByUserId(@Param("userId") Long userId);
}
