-- Dump the code -> candidates tables of the Kindle version, for the Kotlin unit test to compare.
-- Run with LuaJIT (WSL):
--   luajit tools/kindle-compare.lua <koreader-zhuyin dir> <out dir>
-- Writes kindle-dachen.txt and kindle-hsu.txt in <out dir>.
-- Line: <code> TAB <candidates separated by one space>
-- Line: #COLLISION TAB <code> TAB <readings separated by one space>
-- Only common.convert is used. The KOReader modules that common.lua loads are replaced by stubs.

local repo, outdir = arg[1], arg[2]
if not (repo and outdir) then
    io.stderr:write("usage: luajit kindle-compare.lua <koreader-zhuyin dir> <out dir>\n")
    os.exit(2)
end

package.preload["ui/data/keyboardlayouts/generic_ime"] = function() return {} end
package.preload["util"] = function() return {} end
package.preload["gettext"] = function() return function(s) return s end end

local common = dofile(repo .. "/patches/zhuyin/common.lua")
local data = dofile(repo .. "/patches/zhuyin/data.lua")

local n_readings = 0
for _ in pairs(data) do n_readings = n_readings + 1 end

local function dump(name, codes)
    local code_map, collisions = common.convert(data, codes)
    local keys = {}
    for code in pairs(code_map) do keys[#keys + 1] = code end
    table.sort(keys)
    local f = assert(io.open(outdir .. "/" .. name, "wb"))
    for _, code in ipairs(keys) do
        f:write(code, "\t", table.concat(code_map[code], " "), "\n")
    end
    for _, c in ipairs(collisions) do
        f:write("#COLLISION\t", c.code, "\t", table.concat(c.readings, " "), "\n")
    end
    f:close()
    print(name, "codes=" .. #keys, "collisions=" .. #collisions)
end

print("readings in data.lua: " .. n_readings)
dump("kindle-dachen.txt", common.DACHEN_CODES)
dump("kindle-hsu.txt", common.HSU_CODES)
