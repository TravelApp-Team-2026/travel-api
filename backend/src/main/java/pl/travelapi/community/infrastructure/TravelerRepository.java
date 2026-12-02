package pl.travelapi.community.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import pl.travelapi.community.domain.TravelerSummary;
import pl.travelapi.user.domain.User;

/** Read-only queries about users with a public profile. */
public interface TravelerRepository extends Repository<User, Long> {

	@Query("""
			select new pl.travelapi.community.domain.TravelerSummary(u.id, u.displayName, count(t.id))
			from User u
			left join Trip t on t.user = u
			where u.publicProfile = true
			group by u.id, u.displayName
			order by u.displayName asc, u.id asc
			""")
	List<TravelerSummary> findPublicTravelers();

	/** {@code locate} instead of {@code like}, so {@code %} and {@code _} in the query are plain text. */
	@Query("""
			select new pl.travelapi.community.domain.TravelerSummary(u.id, u.displayName, count(t.id))
			from User u
			left join Trip t on t.user = u
			where u.publicProfile = true
				and locate(lower(:query), lower(u.displayName)) > 0
			group by u.id, u.displayName
			order by u.displayName asc, u.id asc
			""")
	List<TravelerSummary> findPublicTravelersByName(@Param("query") String query);

	@Query("select u from User u where u.id = :userId and u.publicProfile = true")
	Optional<User> findPublicById(@Param("userId") long userId);
}
