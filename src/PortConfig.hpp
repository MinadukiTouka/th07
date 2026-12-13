#pragma once

namespace PortConfig
{
// Reads th07_port.cfg from the pref path. Missing file = defaults.
void Load();

bool LeftHanded();
bool CheatMove();

// "jp", "zh" or "en".
const char *Language();
} // namespace PortConfig
