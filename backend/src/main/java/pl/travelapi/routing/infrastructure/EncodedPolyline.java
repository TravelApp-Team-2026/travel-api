package pl.travelapi.routing.infrastructure;

import java.util.ArrayList;
import java.util.List;
import pl.travelapi.routing.domain.GeoPoint;

/**
 * Decodes the Google encoded polyline format: latitude first, each value a difference to the previous
 * point, multiplied by 10 to the power of {@code precision} (5 in the original format, 6 in Transitous).
 */
final class EncodedPolyline {

	private EncodedPolyline() {
	}

	static List<GeoPoint> decode(String encoded, int precision) {
		double factor = Math.pow(10, precision);
		List<GeoPoint> points = new ArrayList<>();
		int[] index = { 0 };
		long latitude = 0;
		long longitude = 0;
		while (index[0] < encoded.length()) {
			latitude += nextValue(encoded, index);
			longitude += nextValue(encoded, index);
			points.add(new GeoPoint(latitude / factor, longitude / factor));
		}
		return points;
	}

	private static long nextValue(String encoded, int[] index) {
		long result = 0;
		int shift = 0;
		int chunk;
		do {
			if (index[0] >= encoded.length()) {
				throw new IllegalArgumentException("Encoded polyline ends in the middle of a value");
			}
			chunk = encoded.charAt(index[0]++) - 63;
			result |= (long) (chunk & 0x1f) << shift;
			shift += 5;
		}
		while (chunk >= 0x20);
		return (result & 1) != 0 ? ~(result >> 1) : result >> 1;
	}
}
