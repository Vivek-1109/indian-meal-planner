package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.repository.LocationRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Location normalization and lookup service used by importers and price queries.
 */
@Service
@Transactional(readOnly = true)
public class LocationService {

    private final LocationRepository locationRepository;

    public LocationService(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Transactional
    public Location findOrCreate(String state, String district, String market) {
        String normalizedState = Location.normalizeRequired(state);
        String normalizedDistrict = Location.normalizeOptional(district);
        String normalizedMarket = Location.normalizeOptional(market);

        return locationRepository
                .findByStateIgnoreCaseAndDistrictIgnoreCaseAndMarketIgnoreCase(
                        normalizedState, normalizedDistrict, normalizedMarket)
                .orElseGet(() -> locationRepository.save(
                        new Location(normalizedState, normalizedDistrict, normalizedMarket)));
    }

    public Optional<Location> resolveQueryLocation(String locationParam) {
        if (locationParam == null || locationParam.isBlank()) {
            return Optional.empty();
        }
        String trimmed = locationParam.trim();
        try {
            long id = Long.parseLong(trimmed);
            return Optional.of(locationRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Location not found: " + id)));
        } catch (NumberFormatException ignored) {
            List<Location> matches = locationRepository.findBestMatchingLocations(trimmed);
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
        }
    }
}

