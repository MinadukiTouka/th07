#include "PortConfig.hpp"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

#include "FileSystem.hpp"

namespace
{
bool g_LeftHanded = false;
bool g_CheatMove = false;
char g_Language[8] = "jp";
} // namespace

namespace PortConfig
{
void Load()
{
    g_LeftHanded = false;
    g_CheatMove = false;
    std::strcpy(g_Language, "jp");

    std::string path = FileSystem::GetPrefPath("th07_port.cfg");
    std::FILE *file = std::fopen(path.c_str(), "r");
    if (!file)
    {
        return;
    }

    char line[128];
    while (std::fgets(line, sizeof(line), file))
    {
        if (std::strncmp(line, "left_handed=", 12) == 0)
        {
            g_LeftHanded = std::atoi(line + 12) != 0;
        }
        else if (std::strncmp(line, "cheat_move=", 11) == 0)
        {
            g_CheatMove = std::atoi(line + 11) != 0;
        }
        else if (std::strncmp(line, "language=", 9) == 0)
        {
            std::strncpy(g_Language, line + 9, sizeof(g_Language) - 1);
            g_Language[sizeof(g_Language) - 1] = '\0';
            char *end = g_Language;
            while (*end && *end != '\r' && *end != '\n' && *end != ' ')
            {
                end++;
            }
            *end = '\0';
        }
    }
    std::fclose(file);
}

bool LeftHanded()
{
    return g_LeftHanded;
}

bool CheatMove()
{
    return g_CheatMove;
}

const char *Language()
{
    return g_Language;
}
} // namespace PortConfig
