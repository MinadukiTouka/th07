#pragma once

// Android-only in-game port menu state. The Java overlay owns the UI; the
// native game loop checks this flag to suspend the game (and its audio) while
// the menu is visible.
namespace PortMenu
{
void SetOpen(bool open);
bool IsOpen();
} // namespace PortMenu
