package pl.travelapi.community.domain;

/** A public traveler on the list: no e-mail, only what other users may see. */
public record TravelerSummary(long id, String displayName, long tripCount) {
}
