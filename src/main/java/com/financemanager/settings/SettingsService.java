package com.financemanager.settings;

import com.financemanager.common.exception.InvalidRequestException;
import com.financemanager.common.exception.ResourceNotFoundException;
import com.financemanager.user.User;
import com.financemanager.user.UserRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.regex.Pattern;

@Service
public class SettingsService {

	private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
	private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()-]+$");

	private final UserSettingsRepository settingsRepository;
	private final UserRepository userRepository;

	public SettingsService(UserSettingsRepository settingsRepository, UserRepository userRepository) {
		this.settingsRepository = settingsRepository;
		this.userRepository = userRepository;
	}

	/** Stored settings, or defaults whose profile is prefilled from the account until the first save. */
	public SettingsData get(String userId) {
		return settingsRepository.findByUserId(userId).map(UserSettings::getData)
				.orElseGet(() -> {
					User user = userRepository.findById(userId)
							.orElseThrow(() -> new ResourceNotFoundException("User not found"));
					return SettingsData.defaults(user.getName(), user.getEmail());
				});
	}

	public SettingsData update(String userId, SettingsData data) {
		SettingsData clean = validated(data);
		try {
			return write(userId, clean);
		} catch (DuplicateKeyException ex) {
			// Another request created this user's settings between our read and our insert (unique userId index);
			// the document exists now, so a second attempt updates it.
			return write(userId, clean);
		}
	}

	private SettingsData write(String userId, SettingsData clean) {
		UserSettings settings = settingsRepository.findByUserId(userId).orElseGet(() -> {
			UserSettings created = new UserSettings();
			created.setUserId(userId);
			created.setCreatedAt(Instant.now());
			return created;
		});
		settings.setData(clean);
		settings.setUpdatedAt(Instant.now());
		return settingsRepository.save(settings).getData();
	}

	/** Same profile rules as the frontend (validateProfile); also trims the text fields. */
	public SettingsData validated(SettingsData data) {
		SettingsData.Profile p = data.profile();
		String name = trim(p.fullName());
		String email = trim(p.email());
		String phone = trim(p.phone());
		String avatar = trim(p.avatarUrl());

		if (name.isEmpty()) {
			throw new InvalidRequestException("Full name is required");
		}
		if (!email.isEmpty() && !EMAIL.matcher(email).matches()) {
			throw new InvalidRequestException("Enter a valid email address");
		}
		if (!phone.isEmpty()) {
			int digits = phone.replaceAll("\\D", "").length();
			if (!PHONE.matcher(phone).matches() || digits < 7 || digits > 15) {
				throw new InvalidRequestException("Enter a valid phone number (7-15 digits)");
			}
		}
		if (!avatar.isEmpty() && !isHttpUrl(avatar)) {
			throw new InvalidRequestException("Enter a valid http(s) image URL");
		}
		return new SettingsData(new SettingsData.Profile(name, email, phone, avatar), data.appearance(),
				data.regional(), data.notifications(), data.preferences());
	}

	private static String trim(String value) {
		return value == null ? "" : value.trim();
	}

	private static boolean isHttpUrl(String value) {
		try {
			URI uri = URI.create(value);
			return ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null;
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}
}
