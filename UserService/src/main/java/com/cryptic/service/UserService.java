package com.cryptic.service;

import com.cryptic.model.Address;
import com.cryptic.model.User;
import com.cryptic.repo.AddressRepository;
import com.cryptic.repo.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final AddressRepository addressRepository;

    public UserService(UserRepository userRepository,
                       AddressRepository addressRepository) {
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
    }

    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    public List<Address> getAddresses(Long userId) {
        return addressRepository.findByUserId(userId);
    }

    public Optional<Address> getDefaultAddress(Long userId) {
        return addressRepository.findByUserIdAndIsDefaultTrue(userId);
    }

    /**
     * Adds an address for the user. A user always has exactly one default once they
     * have any address: the first one becomes the default automatically, and adding
     * a new default demotes the old one in the same transaction.
     */
    public Address addAddress(Long userId, String label, String line1,
                              String city, String pincode, boolean isDefault) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));

        Optional<Address> currentDefault = addressRepository.findByUserIdAndIsDefaultTrue(userId);
        boolean makeDefault = isDefault || currentDefault.isEmpty();
        if (makeDefault) {
            currentDefault.ifPresent(existing -> existing.setDefault(false));
        }

        return addressRepository.save(
                new Address(user, label.trim(), line1.trim(), city.trim(), pincode.trim(), makeDefault));
    }
}
