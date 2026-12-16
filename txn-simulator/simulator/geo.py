"""Indian cities and distance helpers."""
from __future__ import annotations

import math
import random
from dataclasses import dataclass


@dataclass(frozen=True, slots=True)
class City:
    name: str
    lat: float
    lon: float
    weight: float   # rough share of the user population


CITIES: tuple[City, ...] = (
    City("Mumbai", 19.0760, 72.8777, 12),
    City("Delhi", 28.6139, 77.2090, 12),
    City("Bengaluru", 12.9716, 77.5946, 11),
    City("Hyderabad", 17.3850, 78.4867, 8),
    City("Chennai", 13.0827, 80.2707, 7),
    City("Kolkata", 22.5726, 88.3639, 7),
    City("Pune", 18.5204, 73.8567, 6),
    City("Ahmedabad", 23.0225, 72.5714, 5),
    City("Jaipur", 26.9124, 75.7873, 4),
    City("Lucknow", 26.8467, 80.9462, 4),
    City("Surat", 21.1702, 72.8311, 3),
    City("Indore", 22.7196, 75.8577, 3),
    City("Bhopal", 23.2599, 77.4126, 2),
    City("Patna", 25.5941, 85.1376, 3),
    City("Chandigarh", 30.7333, 76.7794, 2),
    City("Kochi", 9.9312, 76.2673, 2),
    City("Guwahati", 26.1445, 91.7362, 2),
    City("Nagpur", 21.1458, 79.0882, 2),
    City("Visakhapatnam", 17.6868, 83.2185, 2),
    City("Coimbatore", 11.0168, 76.9558, 2),
)

EARTH_RADIUS_KM = 6371.0


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Great-circle distance between two points. Same formula as the Java detector."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * EARTH_RADIUS_KM * math.asin(math.sqrt(a))


def jitter(rng: random.Random, city: City, km: float = 8.0) -> tuple[float, float]:
    """A point within roughly `km` of the city centre (1 degree of latitude ~ 111 km)."""
    d = km / 111.0
    return round(city.lat + rng.uniform(-d, d), 5), round(city.lon + rng.uniform(-d, d), 5)


def pick_city(rng: random.Random) -> City:
    return rng.choices(CITIES, weights=[c.weight for c in CITIES], k=1)[0]


def far_city(rng: random.Random, origin: City, min_km: float = 800) -> City:
    """A city at least `min_km` away, used for impossible-travel injection."""
    far = [c for c in CITIES if haversine_km(origin.lat, origin.lon, c.lat, c.lon) >= min_km]
    return rng.choice(far)
