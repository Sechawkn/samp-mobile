#pragma once

// Text shown to the player, in the language chosen in the launcher.
namespace Lang {
	bool english();	// defined in Settings.cpp
}

// A macro, not a function: both texts stay string literals at the call site,
// so the compiler can still check format strings (-Wformat-security).
#define LANG_T(indonesian, english_text) (Lang::english() ? (english_text) : (indonesian))
