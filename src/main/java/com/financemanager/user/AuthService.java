package com.financemanager.user;

import com.financemanager.category.CategoryService;
import com.financemanager.common.exception.DuplicateResourceException;
import com.financemanager.config.JwtService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;

@Service
public class AuthService {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final CategoryService categoryService;

	public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
			CategoryService categoryService) {
		this.categoryService = categoryService;
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	public AuthResponse register(RegisterRequest request) {
		String email = normalize(request.email());
		if (userRepository.existsByEmail(email)) {
			throw new DuplicateResourceException("Email is already registered");
		}
		Instant now = Instant.now();
		User user = new User();
		user.setName(request.name().trim());
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(request.password()));
		user.setCreatedAt(now);
		user.setUpdatedAt(now);
		User saved = userRepository.save(user);
		categoryService.seedDefaults(saved.getId());
		return toAuthResponse(saved);
	}

	public AuthResponse login(LoginRequest request) {
		User user = userRepository.findByEmail(normalize(request.email()))
				.filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
				.orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
		return toAuthResponse(user);
	}

	private AuthResponse toAuthResponse(User user) {
		JwtService.IssuedToken token = jwtService.issueToken(user.getId());
		return new AuthResponse(token.value(), "Bearer", token.expiresInSeconds(), UserResponse.from(user));
	}

	private static String normalize(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}
}
