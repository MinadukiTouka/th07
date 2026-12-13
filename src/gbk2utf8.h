#pragma once

#include "inttypes.hpp"

#include <string>

// GBK (CP936) -> UTF-8, used for the Chinese game data. The table is generated
// from the standard GBK codec by tools/gen_gbk_table.py.
std::string gbk2utf8(const std::string &input);
