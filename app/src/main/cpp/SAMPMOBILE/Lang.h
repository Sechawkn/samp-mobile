#pragma once

// Text shown to the player, in the language chosen in the launcher.
namespace Lang {
	bool english();	// defined in Settings.cpp

	inline const char* t(const char* indonesian, const char* englishText) {
		return english() ? englishText : indonesian;
	}
}
