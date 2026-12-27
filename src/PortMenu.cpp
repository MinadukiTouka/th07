#include "PortMenu.hpp"

#include <atomic>

#ifdef __ANDROID__
#include <jni.h>
#endif

namespace
{
std::atomic<bool> g_PortMenuOpen{false};
}

namespace PortMenu
{
void SetOpen(bool open)
{
    g_PortMenuOpen.store(open, std::memory_order_release);
}

bool IsOpen()
{
    return g_PortMenuOpen.load(std::memory_order_acquire);
}
} // namespace PortMenu

#ifdef __ANDROID__

// Called from PerfectCherryBlossom when the long-press Esc port menu is shown
// or dismissed. The game thread consumes the transition in GameWindow::Render.
extern "C" JNIEXPORT void JNICALL
Java_com_zun_th07_PerfectCherryBlossom_nativeSetPortMenu(JNIEnv *, jclass, jboolean open)
{
    PortMenu::SetOpen(open != 0);
}

#endif
