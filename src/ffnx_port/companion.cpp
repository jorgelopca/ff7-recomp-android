// companion.cpp - live game state for the Thor's bottom screen (docs/ROADMAP.md M7), and the
// commands its touch buttons send.
//
// The bottom screen is an Android view (android/.../CompanionView.java) that polls
// ff7_companion_json() a few times a second from the UI thread. The snapshot is built on the
// game thread (ff7_companion_frame, once per frame from ffnx_recomp::step_code): reading the
// mode calls into the game, which only that thread may do. The UI thread copies the last one.
// Commands go the other way through a mailbox the game thread drains in the same call
// (FFNx's toggles draw popups; save states run there).
#include <atomic>
#include <chrono>
#include <mutex>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include "common.h"
#include "globals.h"
#include "gamehacks.h"
#include "log.h"
#include "ff7_text_utf8.h"
#include <algorithm>
#include <map>
#include <vector>
#include "ff7.h"
#include "ff7_savestate.h"

extern "C" void ff7_ss_location(char *out, unsigned n, uint32_t *play_seconds);   // savestate_ffnx.cpp
std::string ffnx_companion_layout_json();                                          // companion_render.cpp
std::string ff7_bm_json();                                                         // battle_menu.cpp
extern "C" void ff7_bm_tick();

extern "C" int ff7_battle_hp_at_impact(int i, int hp);   // rumble.cpp: HP as of the hits shown

namespace {

std::atomic<int> g_command{0};
std::mutex g_snap_lock;
std::string g_snap = "{\"ready\":0}";

// FF7 text to JSON-safe UTF-8 (accented letters kept, #111; control bytes dropped).
std::string ff7_name(const char *s, size_t n) { return ff7text::to_utf8(s, n); }

const char *mode_name(int m) {
    switch (m) {
    case MODE_FIELD: return "field";
    case MODE_BATTLE: return "battle";
    case MODE_WORLDMAP: return "world";
    case MODE_MENU: return "menu";
    default: return "other";
    }
}

// Each actor's ATB gauge in battle (0..0xFFFF), 0x44 bytes apart (1.02 US).
constexpr uint32_t k_atb = 0x9A8B14, k_atb_stride = 0x44;
// The battle scene's enemy type records (name, level, ..., HP at +0xA4), 1.02 US.
constexpr uint32_t k_scene_enemies = 0x9A8E9C;
// The field script's UC flag (opcode 0x33, handler 0x614155): non-zero while the script has
// taken the player's control away (cutscenes). The handler stores it at field global +0x32 and
// mirrors it here (1.02 US).
constexpr uint32_t k_field_uc = 0xCC040C;

// A cutscene: a movie playing, or a field scene running with the player's control taken.
bool cinematic(int mode) {
    if (ff7_externals.movie_object && ff7_externals.movie_object->is_playing) return true;
    return mode == MODE_FIELD && *(const volatile uint8_t *)(uintptr_t)k_field_uc != 0;
}

}  // namespace

// ---- the bottom screen's tabs (CompanionView): names from the game's own text --------------
// kernel2.bin's text sections, loaded by FFNx (ff7/kernel.cpp): kernel sections 10..27 at
// index section - 10. Each is a table of u16 offsets, then FF7 text.
extern char *kernel2_sections[20];
extern uint32_t kernel2_section_counter;

namespace {

constexpr int k_desc_items = 2, k_desc_weapons = 3, k_desc_armor = 4, k_desc_acc = 5,
              k_desc_materia = 6, k_desc_keys = 7;
constexpr int k_txt_items = 10, k_txt_weapons = 11, k_txt_armor = 12, k_txt_acc = 13,
              k_txt_materia = 14, k_txt_keys = 15;

std::string ff7_desc(const char *s, size_t n) {
    std::string out;
    for (size_t i = 0; i < n; i++) {
        unsigned char c = (unsigned char)s[i];
        if (c == 0xFF) break;
        if (c <= 0x5E) {
            char a = (char)(c + 0x20);
            if (a == '"' || a == '\\') continue;
            out += a;
        } else {
            out += ff7text::high(c);
        }
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}

std::string ktext(int sec, unsigned i) {
    if ((uint32_t)sec >= kernel2_section_counter || !kernel2_sections[sec]) return "";
    const char *s = kernel2_sections[sec];
    const uint16_t *off = (const uint16_t *)s;
    if (i >= off[0] / 2u) return "";
    return ff7_name(s + off[i], 40);
}

std::string kdesc(int sec, unsigned i) {
    if ((uint32_t)sec >= kernel2_section_counter || !kernel2_sections[sec]) return "";
    const char *s = kernel2_sections[sec];
    const uint16_t *off = (const uint16_t *)s;
    if (i >= off[0] / 2u) return "";
    return ff7_desc(s + off[i], 96);
}

// An inventory or enemy item number: 0-127 items, 128-255 weapons, 256-287 armor, 288-319
// accessories (checked against scene.bin: Guard Scorpion drops the Assault Gun, 0x80+x).
std::string item_name(unsigned id) {
    if (id < 128) return ktext(k_txt_items, id);
    if (id < 256) return ktext(k_txt_weapons, id - 128);
    if (id < 288) return ktext(k_txt_armor, id - 256);
    if (id < 320) return ktext(k_txt_acc, id - 288);
    return "";
}

std::string item_desc(unsigned id) {
    if (id < 128) return kdesc(k_desc_items, id);
    if (id < 256) return kdesc(k_desc_weapons, id - 128);
    if (id < 288) return kdesc(k_desc_armor, id - 256);
    if (id < 320) return kdesc(k_desc_acc, id - 288);
    return "";
}

unsigned link_mask(const char *slots) {
    unsigned m = 0;
    for (int p = 0; p < 4; p++) {
        unsigned char a = (unsigned char)slots[p * 2];
        unsigned char b = (unsigned char)slots[p * 2 + 1];
        if ((a == 2 || a == 6) && (b == 3 || b == 7)) m |= (1u << p);
    }
    return m;
}

void json_list(std::string &j, const char *key, const std::string *v, int n) {
    j += "\""; j += key; j += "\":[";
    for (int i = 0; i < n; i++) { if (i) j += ","; j += "\""; j += v[i]; j += "\""; }
    j += "],";
}

const char *const k_elements[16] = { "Fire", "Ice", "Lightning", "Earth", "Poison", "Gravity", "Water", "Wind",
                                      "Holy", "Restorative", "Cut", "Hit", "Punch", "Shoot", "Shout", "Hidden" };
const char *const k_statuses[32] = { "Death", "Near-death", "Sleep", "Poison", "Sadness", "Fury", "Confu", "Silence",
                                     "Haste", "Slow", "Stop", "Frog", "Mini", "Slow-numb", "Petrify", "Regen",
                                     "Barrier", "MBarrier", "Reflect", "Dual", "Shield", "D.Sentence", "Manipulate",
                                     "Berserk", "Peerless", "Paralyzed", "Darkness", "Dual-Drain", "DeathForce",
                                     "Resist", "Lucky Girl", "Imprisoned" };
// statuses worth naming as immunities (what a player would try to inflict)
constexpr uint32_t k_inflictable = (1u << 0) | (1u << 2) | (1u << 3) | (1u << 4) | (1u << 5) | (1u << 6) | (1u << 7) |
                                   (1u << 9) | (1u << 10) | (1u << 11) | (1u << 12) | (1u << 14) | (1u << 21) |
                                   (1u << 22) | (1u << 23) | (1u << 25) | (1u << 26);
// shown as an enemy's current status (not the internal ones)
constexpr uint32_t k_visible_status = 0x3FFFFFFEu & ~(1u << 19) & ~(1u << 27) & ~(1u << 28) & ~(1u << 30) & ~(1u << 31);

// The scene's enemy record (scene.bin layout, 0xB8 bytes) as Sense would tell it.
void enemy_details(std::string &j, const uint8_t *r, uint32_t status_now) {
    std::string weak[8], absorb[8], voids[8], half[8];
    int nw = 0, na = 0, nv = 0, nh = 0;
    for (int k = 0; k < 8; k++) {
        const unsigned el = r[0x28 + k], rate = r[0x30 + k];
        if (el > 15 || rate == 0xFF) continue;
        const std::string e = k_elements[el];
        switch (rate) {
        case 0x00: weak[nw++] = e + " (KO)"; break;
        case 0x02: weak[nw++] = e; break;
        case 0x04: half[nh++] = e; break;
        case 0x05: voids[nv++] = e; break;
        case 0x06: case 0x07: absorb[na++] = e; break;
        default: break;
        }
    }
    json_list(j, "weak", weak, nw);
    json_list(j, "absorb", absorb, na);
    json_list(j, "void", voids, nv);
    json_list(j, "half", half, nh);
    std::string steal[4], drop[4];
    int ns = 0, nd = 0;
    for (int k = 0; k < 4; k++) {
        const unsigned rate = r[0x88 + k], id = *(const uint16_t *)(r + 0x8C + 2 * k);
        if (id == 0xFFFF) continue;
        std::string n = item_name(id);
        if (n.empty()) continue;
        if (rate >= 0x80) steal[ns++] = n; else drop[nd++] = n;
    }
    json_list(j, "steal", steal, ns);
    json_list(j, "drop", drop, nd);
    const unsigned morph = *(const uint16_t *)(r + 0xA0);
    j += "\"morph\":\"" + (morph == 0xFFFF ? std::string() : item_name(morph)) + "\",";
    // the mask holds the statuses that can be inflicted: a clear bit is an immunity (bosses
    // clear Death, Sleep, Confu, Stop...; ordinary enemies have FFFFFFFF)
    const uint32_t can = *(const uint32_t *)(r + 0xB0);
    std::string imm[32], now[32];
    int ni = 0, nn = 0;
    for (int b = 0; b < 32; b++) {
        if ((k_inflictable >> b & 1) && !(can >> b & 1)) imm[ni++] = k_statuses[b];
        if ((k_visible_status >> b & 1) && (status_now >> b & 1)) now[nn++] = k_statuses[b];
    }
    json_list(j, "immune", imm, ni);
    json_list(j, "status", now, nn);
}

// Equipped materia: name, id, slot, AP, AP for the next level (kernel.bin section 9: four u16 level
// thresholds in hundreds of AP, FFFF past the last level). nx -1: mastered; -2: no levels.
int materia_level(const uint8_t *mdata, unsigned id, unsigned ap, int *out_levels = nullptr, long *out_nx = nullptr) {
    long nx = -2;
    int lv = 1, levels = 1;
    if (mdata && id < 96) {
        const uint16_t *th = (const uint16_t *)(mdata + 0x14 * id);
        for (int k = 0; k < 4 && th[k] != 0xFFFF; k++) {
            levels++;
            if (ap >= th[k] * 100u) lv++;
            else if (nx < 0) nx = th[k] * 100L;
        }
        if (levels > 1 && (nx < 0 || ap == 0xFFFFFF)) nx = -1;
    }
    if (out_levels) *out_levels = levels;
    if (out_nx) *out_nx = nx;
    return lv;
}

void materia_json(std::string &j, const savemap_char &c) {
    const uint8_t *mdata = (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[8];
    j += ",\"mat\":[";
    bool first = true;
    for (int s = 0; s < 16; s++) {
        const uint32_t m = c.equipped_materia[s];
        const unsigned id = m & 0xFF, ap = m >> 8;
        if (id == 0xFF || m == 0xFFFFFFFFu) continue;
        std::string name = ktext(k_txt_materia, id);
        if (name.empty()) continue;
        long nx = -2;
        int levels = 1;
        int lv = materia_level(mdata, id, ap, &levels, &nx);
        char b[200];
        snprintf(b, sizeof b, "%s{\"n\":\"%s\",\"id\":%u,\"s\":%d,\"ap\":%u,\"nx\":%ld,\"lv\":%d,\"lvs\":%d,\"arm\":%d}",
                 first ? "" : ",", name.c_str(), id, s, ap == 0xFFFFFF ? 0 : ap, nx, lv, levels, s >= 8 ? 1 : 0);
        j += b;
        first = false;
    }
    j += "]";
}

// Items, key items, counters, vehicles: the savemap (offsets checked against a mid-game save).
void savemap_json(std::string &j, const savemap *sm, bool world) {
    const uint8_t *s = (const uint8_t *)sm;
    j += "\"inv\":[";
    bool first = true;
    for (int i = 0; i < 320; i++) {
        const uint16_t w = sm->items[i];
        if (w == 0xFFFF) continue;
        const unsigned id = w & 0x1FF, qty = w >> 9;
        std::string n = item_name(id);
        if (n.empty() || !qty) continue;
        std::string d = j.size() < 52000 ? item_desc(id) : std::string();
        char b[48];
        snprintf(b, sizeof b, ",%u,%d,\"", qty, id < 128 ? 0 : 1);
        if (!first) j += ",";
        j += "[\""; j += n; j += "\""; j += b; j += d; j += "\"]";
        first = false;
    }
    j += "],\"keys\":[";
    std::string kdescs = "\"kdesc\":[";
    first = true;
    for (int i = 0; i < 64; i++) {                      // 0x0BE4: one bit per key item
        if (!(s[0x0BE4 + i / 8] >> (i % 8) & 1)) continue;
        std::string n = ktext(k_txt_keys, i);
        if (n.empty()) continue;
        std::string d = kdesc(k_desc_keys, i);
        j += first ? "\"" : ",\""; j += n; j += "\"";
        kdescs += first ? "\"" : ",\""; kdescs += d; kdescs += "\"";
        first = false;
    }
    j += "]," + kdescs + "],";
    // Distinct owned materia (inventory + active party's equipped) for combo suggestions,
    // plus Enemy Skill (id 44) learned 24-bit masks.
    const uint8_t *mdata = (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[8];
    int best_lv[96] = {};
    uint32_t eskill_all = 0;
    int eskill_eq = -1;
    auto note_mat = [&](uint32_t m, bool equipped) {
        const unsigned id = m & 0xFF, ap = m >> 8;
        if (id >= 96 || m == 0xFFFFFFFFu) return;
        if (id == 44) {
            uint32_t mask = ap & 0xFFFFFFu;
            eskill_all |= mask;
            if (equipped) eskill_eq = (eskill_eq < 0 ? 0 : eskill_eq) | (int)mask;
        }
        int lv = materia_level(mdata, id, ap);
        if (lv > best_lv[id]) best_lv[id] = lv;
    };
    for (int i = 0; i < 200; i++) note_mat(sm->materia[i], false);
    bool in_party[9] = {};
    for (int slot = 0; slot < 3; slot++) {
        const unsigned cid = (unsigned char)sm->party_members[slot];
        if (cid < 9) in_party[cid] = true;
    }
    for (int cid = 0; cid < 9; cid++) {
        for (int k = 0; k < 16; k++) note_mat(sm->chars[cid].equipped_materia[k], in_party[cid]);
    }
    j += "\"omat\":[";
    first = true;
    for (unsigned id = 0; id < 96; id++) {
        if (best_lv[id] <= 0) continue;
        std::string mn = ktext(k_txt_materia, id);
        if (mn.empty()) continue;
        char mb[128];
        snprintf(mb, sizeof mb, "%s[%u,\"%s\",%d]", first ? "" : ",", id, mn.c_str(), best_lv[id]);
        j += mb;
        first = false;
    }
    j += "],";
    {
        // Collectibles live state: Turtle's Paradise flyers (0x0D66), 1/35 Soldiers (id=95),
        // Lv4 Limits learned mask (chars 0..8), and owned notable item/equip IDs (>= 87).
        bool own_id[320] = {};
        unsigned soldiers = 0;
        for (int i = 0; i < 320; i++) {
            const uint16_t raw = sm->items[i];
            if (raw == 0xFFFF) continue;
            const unsigned id = raw & 0x1FF, qty = raw >> 9;
            if (qty == 0 || id >= 320) continue;
            if (id == 95) soldiers += qty;
            if (id >= 87) own_id[id] = true;
        }
        unsigned lim4_mask = 0;
        for (int cid = 0; cid < 9; cid++) {
            const savemap_char &ch = sm->chars[cid];
            if (ch.learned_limit_break & 0x200u) lim4_mask |= (1u << cid);
            unsigned w = (unsigned char)ch.equipped_weapon;
            unsigned a = (unsigned char)ch.equipped_armor;
            unsigned ac = (unsigned char)ch.field_1E;
            if (w < 128) own_id[128 + w] = true;
            if (a < 32) own_id[256 + a] = true;
            if (ac < 32) own_id[288 + ac] = true;
        }
        char cb[128];
        snprintf(cb, sizeof cb, "\"turtles\":%u,\"soldiers\":%u,\"lim4\":%u,\"oitems\":[",
                 (unsigned)s[0x0D66], soldiers, lim4_mask);
        j += cb;
        bool of = true;
        for (unsigned id = 87; id < 320; id++) {
            if (!own_id[id]) continue;
            char ib[16];
            snprintf(ib, sizeof ib, "%s%u", of ? "" : ",", id);
            j += ib;
            of = false;
        }
        j += "],";
    }
    {
        char eb[96];
        snprintf(eb, sizeof eb, "\"eskill\":%u,\"eskill_eq\":%d,\"choco\":[", eskill_all, eskill_eq);
        j += eb;
        bool cf = true;
        auto put_choco = [&](int idx, const chocobo_slot &ch) {
            unsigned t = (unsigned char)ch.type;
            if (ch.max_speed == 0 || t > 4) return;
            char cb[96];
            snprintf(cb, sizeof cb, "%s[%d,%u,%d,%u,%u,%u]", cf ? "" : ",", idx, t,
                     ch.is_female ? 1 : 0, (unsigned)ch.speed, (unsigned)ch.max_speed, (unsigned)(unsigned char)ch.n_races_won);
            j += cb;
            cf = false;
        };
        for (int c = 0; c < 4; c++) put_choco(c + 1, sm->chocobo_slots_first[c]);
        for (int c = 0; c < 2; c++) put_choco(c + 5, sm->chocobo_slots_last[c]);
        j += "],";
    }
    unsigned kills = 0;
    for (int c = 0; c < 9; c++) kills += sm->chars[c].num_kills;
    unsigned races = 0;
    for (int c = 0; c < 4; c++) races += (unsigned char)sm->chocobo_slots_first[c].n_races_won;
    for (int c = 0; c < 2; c++) races += (unsigned char)sm->chocobo_slots_last[c].n_races_won;
    char b[256];
    snprintf(b, sizeof b, "\"stats\":{\"battles\":%u,\"escapes\":%u,\"kills\":%u,\"races\":%u,\"countdown\":%u},",
             *(const uint16_t *)(s + 0x0BBC), *(const uint16_t *)(s + 0x0BBE), kills, races, sm->countdown_timer);
    j += b;
    // Date (love) points, 0x0BA7..0x0BAA (the field scripts' bank 1, 3..6; md1stin starts them
    // at 50, 30, 10, 0): Aerith, Tifa, Yuffie, Barret (#71). The highest one
    // decides who asks Cloud out at the Gold Saucer. Names as the player chose them.
    static const int love_char[4] = { 3, 2, 5, 1 };
    j += "\"love\":[";
    for (int i = 0; i < 4; i++) {
        snprintf(b, sizeof b, "%s[\"%s\",%u]", i ? "," : "",
                 ff7_name(sm->chars[love_char[i]].name, sizeof sm->chars[0].name).c_str(), (unsigned)s[0x0BA7 + i]);
        j += b;
    }
    j += "],";
    // world map: x in the low 19 bits of the first word, the model in the 5 above, z in the low 18
    // of the second (leader 0x0F5C, wild chocobo 0x0F64, Tiny Bronco / chocobo 0x0F6C, buggy /
    // Highwind 0x0F74, submarine 0x0F7C, the weapons 0x0F84); which vehicles exist: 0x0C23
    // (1 buggy, 4 Tiny Bronco, 0x10 Highwind)
    bool f = true;
    unsigned shown = 0;                                  // kinds listed, by model bit
    auto put = [&](const char *kind, unsigned x, unsigned z) {
        snprintf(b, sizeof b, "%s[\"%s\",%u,%u]", f ? "" : ",", kind, x, z);
        j += b;
        f = false;
    };
    j += "\"veh\":[";
    // On the world map the game writes those only when it leaves it (a battle, a town): the live
    // ones are its list of map objects (0xE39A00, up to 16 of 0xC0 bytes from 0xE39BC8; #79). The
    // underwater map has its own coordinates.
    if (world && ff7_externals.world_map_type_E045E8 && *ff7_externals.world_map_type_E045E8 == 0) {
        constexpr uint32_t k_list = 0xE39A00, k_pool = 0xE39BC8, k_obj = 0xC0, k_max = 16;
        uint32_t e = *(const uint32_t *)(uintptr_t)k_list;
        for (uint32_t n = 0; n < k_max && e >= k_pool && e < k_pool + k_obj * k_max && (e - k_pool) % k_obj == 0; n++) {
            const world_event_data &o = *(const world_event_data *)(uintptr_t)e;
            const char *kind = nullptr;
            switch (o.model_id) {
            case 3: kind = "highwind"; break;
            case 5: kind = "bronco"; break;
            case 6: kind = "buggy"; break;
            case 11: kind = "ultima"; break;
            case 13: kind = "submarine"; break;
            case 19: kind = "chocobo"; break;
            default: break;
            }
            if (kind && !(shown >> o.model_id & 1) && o.position.x > 0 && o.position.x < 9 * 4 * 8192 &&
                o.position.z > 0 && o.position.z < 7 * 4 * 8192) {
                put(kind, (unsigned)o.position.x, (unsigned)o.position.z);
                shown |= 1u << o.model_id;
            }
            e = *(const uint32_t *)(uintptr_t)e;         // next_ptr
        }
    }
    auto pos = [&](unsigned off, const char *kind, unsigned model) {
        const uint32_t a = *(const uint32_t *)(s + off), z = *(const uint32_t *)(s + off + 4);
        if ((!a && !z) || (shown >> model & 1)) return;
        put(kind, a & 0x7FFFF, z & 0x3FFFF);
    };
    const unsigned veh = s[0x0C23];
    if (veh & 0x10) pos(0x0F74, "highwind", 3);
    else if (veh & 0x01) pos(0x0F74, "buggy", 6);
    if (veh & 0x04) pos(0x0F6C, "bronco", 5);
    if (s[0x0C22] & 0x01) pos(0x0F64, "chocobo", 19);
    j += "],";
    const uint32_t lx = *(const uint32_t *)(s + 0x0F5C), lz = *(const uint32_t *)(s + 0x0F60);
    if (lx || lz) { snprintf(b, sizeof b, "\"wlead\":[%u,%u],", lx & 0x7FFFF, lz & 0x3FFFF); j += b; }
}

}  // namespace

extern "C" void ff7_companion_command(int cmd) { g_command = cmd; }
extern "C" void ff7_companion_battle_tick();                    // companion_render.cpp
extern "C" void ff7_boosters_frame();                           // boosters.cpp
extern "C" void ff7_achievements_frame();                       // achievements.cpp
extern "C" unsigned ff7_achievements_last(char *title, unsigned size, unsigned *points);
extern "C" void ff7_boosters_command(int cmd);
extern "C" int ff7_booster_speed();
extern "C" double ff7_booster_speed_x();
extern "C" int ff7_booster_slow();
extern "C" int ff7_booster_no_encounters();
extern "C" int ff7_booster_battle;

// The 2x button: 2x on, or back to normal speed. FFNx's own toggle switches the speed hack on
// at its current speed, which is 1x unless the launcher's 2x option set a minimum.
void GameHacks::companionToggleSpeedhack() {
    if (speedhack_enabled && speedhack_current_speed > 1.0) speedhack_enabled = false;
    else { speedhack_current_speed = std::max(speedhack_current_speed, 2.0); speedhack_enabled = true; }
    show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Speed: %2.1lfx", speedhack_enabled ? speedhack_current_speed : 1.0);
    std::fprintf(stderr, "[companion] speed: enabled %d, %.2fx (now %.2fx)\n", (int)speedhack_enabled, speedhack_current_speed, getCurrentSpeedhack());
}

namespace {
// Forward declarations for optimizer undo / presets status reported in snapshot
bool g_has_undo = false;
bool g_builds_loaded = false;
bool g_build_saved[2] = { false, false };
unsigned g_opt_seq = 0;
std::string g_opt_msg;
void ensure_builds_loaded();

// Compute party member's active elemental & status defenses from armor, accessory, and armor links.
void party_defenses_json(std::string &j, const savemap_char &c, unsigned arm_id, unsigned acc, unsigned alink) {
    uint16_t abs_m = 0, null_m = 0, half_m = 0;
    uint32_t st_m = 0;
    if (ff7_externals.armor_data_array && arm_id < 32) {
        const uint8_t *ar = (const uint8_t *)(ff7_externals.armor_data_array + arm_id);
        uint8_t em = ar[0x00];
        uint16_t mask = *(const uint16_t *)(ar + 0x14);
        if (mask != 0 && mask != 0xFFFF) {
            if (em == 0) abs_m |= mask;
            else if (em == 1) null_m |= mask;
            else if (em == 2) half_m |= mask;
        }
    }
    if (ff7_externals.kernel_1to9_sections && acc < 32) {
        const uint8_t *acdata = (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[7];
        if (acdata) {
            const uint8_t *r = acdata + 0x10u * acc;
            uint8_t em = r[0x04];
            uint16_t mask = *(const uint16_t *)(r + 0x06);
            if (mask != 0 && mask != 0xFFFF) {
                if (em == 0) abs_m |= mask;
                else if (em == 1) null_m |= mask;
                else if (em == 2) half_m |= mask;
            }
            st_m |= *(const uint32_t *)(r + 0x08);
        }
    }
    // Linked Armor Elemental (29) and Added Effect (30)
    const uint8_t *mdata = ff7_externals.kernel_1to9_sections
            ? (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[8] : nullptr;
    auto mat_el_mask = [](unsigned id) -> uint16_t {
        switch (id) {
        case 49: case 76: case 84: return 1u << 0;               // Fire
        case 50: case 75: return 1u << 1;                        // Ice
        case 52: case 77: return 1u << 2;                        // Lightning
        case 51: case 78: return 1u << 3;                        // Earth
        case 60: return 1u << 4;                                 // Poison
        case 61: return 1u << 5;                                 // Gravity
        case 80: return 1u << 6;                                 // Water
        case 74: return 1u << 7;                                 // Wind
        case 83: return 1u << 8;                                 // Holy
        case 82: return (1u << 0) | (1u << 1) | (1u << 2);       // Kujata
        case 69: return (1u << 0) | (1u << 1) | (1u << 2) | (1u << 7); // Contain
        case 87: return (1u << 0) | (1u << 1) | (1u << 2) | (1u << 3) | (1u << 7); // Typhon
        default: return 0;
        }
    };
    auto mat_st_mask = [](unsigned id) -> uint32_t {
        switch (id) {
        case 56: return (1u << 2) | (1u << 7);                   // Seal: Sleep, Silence
        case 57: return (1u << 6) | (1u << 23);                  // Mystify: Confu, Berserk
        case 58: return (1u << 11) | (1u << 12);                 // Transform: Frog, Mini
        case 60: return (1u << 3);                               // Poison
        case 65: return (1u << 9) | (1u << 10);                  // Time: Slow, Stop
        case 68: case 79: return (1u << 0);                      // Destruct/Odin: Death
        case 69: return (1u << 6) | (1u << 10) | (1u << 14);     // Contain: Confu, Stop, Petrify
        case 74: return (1u << 10);                              // Choco/Mog: Stop
        case 86: return (1u << 2) | (1u << 3) | (1u << 6) | (1u << 7) | (1u << 11) | (1u << 12); // Hades
        default: return 0;
        }
    };
    for (int p = 0; p < 4; p++) {
        if (!((alink >> p) & 1u)) continue;
        uint32_t ma = c.equipped_materia[8 + p * 2], mb = c.equipped_materia[8 + p * 2 + 1];
        unsigned ida = ma & 0xFF, idb = mb & 0xFF;
        if (ma == 0xFFFFFFFFu || mb == 0xFFFFFFFFu) continue;
        if (ida == 29 || idb == 29) {
            unsigned other = (ida == 29) ? idb : ida;
            int lv = materia_level(mdata, 29, ((ida == 29) ? ma : mb) >> 8);
            uint16_t em = mat_el_mask(other);
            if (lv >= 3) abs_m |= em; else if (lv == 2) null_m |= em; else half_m |= em;
        }
        if (ida == 30 || idb == 30) {
            st_m |= mat_st_mask((ida == 30) ? idb : ida);
        }
    }
    null_m &= ~abs_m;
    half_m &= ~(abs_m | null_m);
    auto emit_el = [&](const char *key, uint16_t mask) {
        if (!mask) return;
        std::string v[16]; int n = 0;
        for (int b = 0; b < 9; b++) if (mask & (1u << b)) v[n++] = k_elements[b];
        if (n) { j += ","; json_list(j, key, v, n); j.pop_back(); }
    };
    emit_el("defabs", abs_m);
    emit_el("defnull", null_m);
    emit_el("defhalf", half_m);
    if (st_m) {
        std::string v[32]; int n = 0;
        int cnt = __builtin_popcount(st_m & k_inflictable);
        if (cnt >= 10) {
            v[n++] = "Ribbon";
        } else {
            for (int b = 0; b < 32; b++) if ((k_inflictable >> b & 1) && (st_m >> b & 1)) v[n++] = k_statuses[b];
        }
        if (n) { j += ","; json_list(j, "defst", v, n); j.pop_back(); }
    }
}

std::string build_snapshot() {
    ensure_builds_loaded();
    if (!ff7_externals.savemap) return "{\"ready\":0}";
    struct game_mode *gm = getmode_cached();
    const int mode = gm ? (int)gm->driver_mode : -1;
    savemap *sm = ff7_externals.savemap;
    // Nothing to show until a game is under way: at the title and its save screen the savemap
    // holds whatever was there (a play time of 1193046 hours). A game starts at its first field,
    // battle or world map, and ends back at the title or the credits.
    static bool in_game = false;
    if (mode == MODE_FIELD || mode == MODE_BATTLE || mode == MODE_WORLDMAP) in_game = true;
    else if (mode == MODE_MAIN_MENU || mode == MODE_CREDITS || mode == MODE_GAMEOVER) in_game = false;
    if (!in_game) return "{\"ready\":0}";

    char loc[64] = "";
    uint32_t seconds = 0;
    ff7_ss_location(loc, sizeof loc, &seconds);
    // The Game Moment (story progress: field bank 1 word 0, savemap +0xBA4) for the missable
    // warnings (Missables.java). FF7_TEST_GM=n in env.txt makes the panels think the story is at n.
    uint16_t moment;
    std::memcpy(&moment, reinterpret_cast<const uint8_t *>(sm) + 0xBA4, 2);
    static const int test_gm = std::getenv("FF7_TEST_GM") ? std::atoi(std::getenv("FF7_TEST_GM")) : -1;
    const int gm_now = test_gm >= 0 ? test_gm : (int)moment;
    for (char *p = loc; *p; p++) if (*p == '"' || *p == '\\') *p = ' ';

    std::string j;
    j.reserve(2048);
    char b[512];
    const unsigned fid_now = (mode == MODE_FIELD && common_externals.current_field_id) ? (unsigned)*common_externals.current_field_id : 0u;
    snprintf(b, sizeof b, "{\"ready\":1,\"mode\":\"%s\",\"loc\":\"%s\",\"fid\":%u,\"gil\":%u,\"time\":%u,\"speed2x\":%d,"
             "\"speed\":%d,\"speedx\":\"%g\",\"gm\":%d,\"slow\":%d,\"noenc\":%d,\"bplus\":%d,\"cine\":%d,\"party\":[",
             mode_name(mode), loc, fid_now, sm->gil, seconds, gamehacks.getCurrentSpeedhack() > 1.0 ? 1 : 0,
             ff7_booster_speed(), ff7_booster_speed_x(), gm_now, ff7_booster_slow(), ff7_booster_no_encounters(), ff7_booster_battle, cinematic(mode) ? 1 : 0);
    j += b;
    {
        char at[96];
        unsigned pts = 0;
        const unsigned seq = ff7_achievements_last(at, sizeof at, &pts);
        for (char *p = at; *p; p++) if (*p == '"' || *p == '\\' || (unsigned char)*p < 0x20) *p = ' ';
        snprintf(b, sizeof b, "\"achseq\":%u,\"ach\":\"%s\",\"achpts\":%u,", seq, at, pts);
        j.insert(j.size() - std::strlen("\"party\":["), b);
    }
    // the world map panel (CompanionView): the party's position on the world map, live while
    // there; wsave: the savemap's two words at 0x0F5C (where the game keeps it between visits)
    {
        if (mode == MODE_WORLDMAP && ff7_externals.world_player_pos_E04918) {
            const vector4<int> &p = *ff7_externals.world_player_pos_E04918;
            snprintf(b, sizeof b, "\"wx\":%d,\"wz\":%d,", p.x, p.z);
            j.insert(j.size() - std::strlen("\"party\":["), b);
        }
        const uint32_t *ws = (const uint32_t *)((const uint8_t *)sm + 0x0F5C);
        snprintf(b, sizeof b, "\"wsave\":[%u,%u],", ws[0], ws[1]);
        j.insert(j.size() - std::strlen("\"party\":["), b);
    }

    const bool battle = mode == MODE_BATTLE && ff7_externals.battle_context;
    bool first = true;
    for (int slot = 0; slot < 3; slot++) {
        const unsigned id = (unsigned char)sm->party_members[slot];
        if (id >= 9) continue;
        const savemap_char &c = sm->chars[id];
        unsigned hp = c.hp, mhp = c.max_hp, mp = c.mp, mmp = c.max_mp;
        // max_hp/max_mp are the game's last stat calculation (menu, battle); a member who
        // joined since has stale ones: the base values are the best guess until then
        if (hp > mhp) mhp = c.base_hp;
        if (mp > mmp) mmp = c.base_mp;
        int atb = -1;
        int back_row = ((unsigned char)c.field_20 == 0xFE) ? 1 : 0;
        std::string pstatus[32];
        int nps = 0;
        if (battle) {
            const battle_actor_vars &a = ff7_externals.battle_context->actor_vars[slot];
            // the HP drops with the hit, not when the action starts (rumble.cpp)
            if (a.maxHP > 0) { hp = (unsigned)ff7_battle_hp_at_impact(slot, a.currentHP); mhp = (unsigned)a.maxHP; mp = a.currentMP; mmp = a.maxMP; }
            atb = *(const uint16_t *)(uintptr_t)(k_atb + k_atb_stride * slot);
            back_row = a.actorRow != 0 ? 1 : 0;
            const uint32_t pmask = k_visible_status | 1u;   // include Death (KO) for party members
            for (int bit = 0; bit < 32; bit++) {
                if ((pmask >> bit & 1) && (a.statusMask >> bit & 1)) pstatus[nps++] = k_statuses[bit];
            }
        } else {
            if (hp == 0) pstatus[nps++] = k_statuses[0];
            if ((unsigned char)c.flags & 0x10) pstatus[nps++] = k_statuses[4];   // Sadness
            if ((unsigned char)c.flags & 0x20) pstatus[nps++] = k_statuses[5];   // Fury
        }
        const unsigned wpn_id = (unsigned char)c.equipped_weapon;
        const unsigned arm_id = (unsigned char)c.equipped_armor;
        unsigned wlink = 0, alink = 0;
        if (ff7_externals.weapon_data_array && wpn_id < 128) wlink = link_mask(ff7_externals.weapon_data_array[wpn_id].field_1C);
        if (ff7_externals.armor_data_array && arm_id < 32) alink = link_mask(ff7_externals.armor_data_array[arm_id].field_9);
        snprintf(b, sizeof b, "%s{\"name\":\"%s\",\"id\":%u,\"lv\":%d,\"hp\":%u,\"mhp\":%u,\"mp\":%u,\"mmp\":%u,\"limit\":%u,\"limlv\":%d,\"atb\":%d,\"back\":%d,\"wlink\":%u,\"alink\":%u,\"expn\":%u,\"kills\":%u,\"liml\":%u,\"limu\":[%u,%u,%u],",
                 first ? "" : ",", ff7_name(c.name, sizeof c.name).c_str(), id, (int)(unsigned char)c.level,
                 hp, mhp, mp, mmp, (unsigned)c.current_limit_bar, (int)c.current_limit_level, atb, back_row, wlink, alink,
                 (unsigned)c.exp_to_next_level, (unsigned)c.num_kills, (unsigned)c.learned_limit_break,
                 (unsigned)c.used_n_limit_1_1, (unsigned)c.field_28, (unsigned)c.field_2A);
        j += b;
        json_list(j, "status", pstatus, nps);
        j.pop_back();   // drop trailing comma before ",\"wpn\""
        const unsigned acc = (unsigned char)c.field_1E;
        party_defenses_json(j, c, arm_id, acc, alink);
        j += ",\"wpn\":\"" + ktext(k_txt_weapons, wpn_id) + "\",\"arm\":\"" +
             ktext(k_txt_armor, arm_id) + "\",\"acc\":\"" +
             (acc < 32 ? ktext(k_txt_acc, acc) : std::string()) + "\"";
        materia_json(j, c);
        j += "}";
        first = false;
    }
    j += "],";
    savemap_json(j, sm, mode == MODE_WORLDMAP);
    uint32_t bl_exp = 0, bl_ap = 0, bl_gil = 0;
    j += "\"enemies\":[";
    if (battle) {
        const battle_ai_context *ctx = ff7_externals.battle_context;
        first = true;
        for (int i = 4; i < 10; i++) {
            if (!(ctx->enemyActorsMask & (1u << i))) continue;
            const battle_actor_vars &a = ctx->actor_vars[i];
            if (a.maxHP <= 0) continue;
            bl_exp += a.expValue;
            bl_ap += a.APValue;
            bl_gil += a.gilValue;
            // the scene's enemy types (up to 3, 0xB8 bytes each, name first); the actor's
            // index is its type (1.02 US)
            std::string name = a.index < 3 ? ff7_name((const char *)(uintptr_t)(k_scene_enemies + 0xB8u * a.index), 32) : "";
            snprintf(b, sizeof b, "%s{\"slot\":%d,\"eid\":%u,\"name\":\"%s\",\"hp\":%d,\"mhp\":%d,\"lv\":%d,", first ? "" : ",", i - 3,
                     (unsigned)a.formationID, name.c_str(), ff7_battle_hp_at_impact(i, a.currentHP), a.maxHP, (int)a.level);
            j += b;
            if (a.index < 3) enemy_details(j, (const uint8_t *)(uintptr_t)(k_scene_enemies + 0xB8u * a.index), a.statusMask);
            j.back() = '}';
            first = false;
        }
    }
    snprintf(b, sizeof b, "],\"bloot\":[%u,%u,%u],\"undo\":%d,\"builds\":%d,\"optseq\":%u,\"optmsg\":\"%s\",",
             bl_exp, bl_ap, bl_gil, g_has_undo ? 1 : 0, (g_build_saved[0] ? 1 : 0) | (g_build_saved[1] ? 2 : 0),
             g_opt_seq, g_opt_msg.c_str());
    j += b;
    j += ff7_bm_json();                  // the touch battle menu (battle_menu.cpp)
    j += "\"layout\":";
    j += ffnx_companion_layout_json();
    j += "}";
    return j;
}
}  // namespace

// ---- Party equipment & materia optimizer (commands 7=all, 8=equip, 9=materia) ----------------
// Safe transaction: operates only in MODE_FIELD / MODE_WORLDMAP on working copies, verifies exact
// conservation of every item and every materia (preserving raw u32 ID+AP) before committing.
namespace {

int count_slots(const uint8_t *slots) {
    int n = 0;
    for (int i = 0; i < 8; i++) if (slots[i] != 0) n++;
    return n;
}

int count_links(const uint8_t *slots) {
    int n = 0;
    for (int p = 0; p < 4; p++) {
        uint8_t a = slots[p * 2], b = slots[p * 2 + 1];
        if ((a == 2 || a == 6) && (b == 3 || b == 7)) n++;
    }
    return n;
}

// Canonical FF7 lore roles by savemap character ID (0..8):
// 0 Cloud (Guerrero/Híbrido), 1 Barret (Tanque/Artillero), 2 Tifa (Luchadora DPS),
// 3 Aeris (Sanadora/Soporte), 4 Red XIII (Velocista/Táctico), 5 Yuffie (Ninja/Morfo),
// 6 Cait Sith (Mago/Soporte), 7 Vincent (Mago Oscuro), 8 Cid (Dragontino DPS).
enum CharRole { ROLE_WARRIOR, ROLE_TANK, ROLE_MONK, ROLE_HEALER, ROLE_SPEED, ROLE_NINJA, ROLE_SUPPORT, ROLE_MAGE, ROLE_DRAGOON };

CharRole char_role(unsigned cid) {
    switch (cid) {
    case 0: return ROLE_WARRIOR;
    case 1: return ROLE_TANK;
    case 2: return ROLE_MONK;
    case 3: return ROLE_HEALER;
    case 4: return ROLE_SPEED;
    case 5: return ROLE_NINJA;
    case 6: return ROLE_SUPPORT;
    case 7: return ROLE_MAGE;
    case 8: return ROLE_DRAGOON;
    default: return ROLE_WARRIOR;
    }
}

int score_weapon(const uint8_t *r, unsigned cid, int strat) {
    uint16_t eq = *(const uint16_t *)(r + 0x0E);
    if (!(eq & (1u << cid))) return -999999;
    CharRole role = char_role(cid);
    int atk = r[0x04];
    int growth = std::min((int)r[0x09], 3);
    const uint8_t *slots = r + 0x1C;
    int ns = count_slots(slots), nl = count_links(slots);
    bool zero_growth = (growth == 0);
    if (ns > 0 && (slots[0] == 1 || slots[0] == 2 || slots[0] == 3)) zero_growth = true;
    int stat_bonus = 0;
    for (int k = 0; k < 4; k++) {
        uint8_t st = r[0x14 + k], amt = r[0x18 + k];
        if (st == 0xFF || amt == 0xFF) continue;
        int w = 2;
        if ((role == ROLE_HEALER || role == ROLE_MAGE || role == ROLE_SUPPORT) && (st == 2 || st == 3)) w = 5; // Mag/Spr
        else if ((role == ROLE_MONK || role == ROLE_WARRIOR || role == ROLE_DRAGOON) && st == 0) w = 4;        // Str
        else if (role == ROLE_TANK && st == 1) w = 4;                                                           // Vit
        else if ((role == ROLE_SPEED || role == ROLE_NINJA) && (st == 4 || st == 5)) w = 4;                     // Dex/Luck
        stat_bonus += amt * w;
    }
    if (strat == 1) {   // Farm AP: maximize Double/Triple growth * slots!
        int eff_g = zero_growth ? 0 : std::max(1, growth);
        return eff_g * ns * 35 + nl * 12 + atk + (zero_growth ? -200 : 0);
    }
    if (role == ROLE_HEALER || role == ROLE_MAGE || role == ROLE_SUPPORT) {
        return atk * 2 + ns * 18 + nl * 26 + (zero_growth && ns > 0 ? -16 : growth * 8) + stat_bonus;
    }
    if (strat == 2) {   // Bosses: attack + linked pairs + slots
        return atk * 4 + ns * 14 + nl * 28 + stat_bonus;
    }
    int atk_w = (role == ROLE_MONK || role == ROLE_DRAGOON || role == ROLE_WARRIOR) ? 4 : 3;
    return atk * atk_w + ns * 12 + nl * 20 + (zero_growth && ns > 0 ? -18 : growth * 8) + stat_bonus;
}

int score_armor(const uint8_t *r, unsigned cid, int strat) {
    uint16_t eq = *(const uint16_t *)(r + 0x12);
    if (!(eq & (1u << cid))) return -999999;
    CharRole role = char_role(cid);
    int def = r[0x02], mdef = r[0x03];
    const uint8_t *slots = r + 0x09;
    int ns = count_slots(slots), nl = count_links(slots);
    int growth = std::min((int)r[0x11], 3);
    bool zero_growth = (growth == 0);
    if (ns > 0 && (slots[0] == 1 || slots[0] == 2 || slots[0] == 3)) zero_growth = true;
    if (strat == 1) {   // Farm AP
        int eff_g = zero_growth ? 0 : std::max(1, growth);
        return eff_g * ns * 35 + nl * 12 + def + mdef + (zero_growth ? -200 : 0);
    }
    int el_b = (r[0x00] <= 2 && *(const uint16_t *)(r + 0x14) != 0 && *(const uint16_t *)(r + 0x14) != 0xFFFF) ? 60 : 0;
    if (role == ROLE_TANK) {   // Barret: strongly favors raw Def/MDef + elemental armor + linked armor slots
        return def * 4 + mdef * 3 + ns * 14 + nl * 26 + el_b + (strat == 2 ? el_b : 0);
    }
    if (role == ROLE_HEALER || role == ROLE_MAGE || role == ROLE_SUPPORT) {
        return def * 2 + mdef * 3 + ns * 18 + nl * 28 + el_b;
    }
    if (strat == 2) {
        return def * 3 + mdef * 3 + ns * 14 + nl * 30 + el_b + 20;
    }
    return def * 2 + mdef * 2 + ns * 14 + nl * 22 + el_b / 2 + (zero_growth && ns > 0 ? -12 : growth * 6);
}

int score_accessory(const uint8_t *r, unsigned cid, int strat) {
    uint16_t eq = *(const uint16_t *)(r + 0x0C);
    if (!(eq & (1u << cid))) return -999999;
    CharRole role = char_role(cid);
    uint8_t spec = r[0x05];
    // Never auto-equip traps: Fury Ring (1 = Berserk) or Curse Ring (2 = Death Sentence)
    if (spec == 1 || spec == 2) return -1000;
    int sc = 0;
    uint32_t st = *(const uint32_t *)(r + 0x08);
    int st_cnt = __builtin_popcount(st);
    // Ribbon is top priority, especially on Healer / Tank / Bosses
    int rib = (strat == 2 ? 900 : 620) + ((role == ROLE_HEALER || role == ROLE_TANK) ? 120 : 0);
    sc += st_cnt >= 10 ? rib : st_cnt * (strat == 2 ? 36 : 28);
    uint8_t el_mod = r[0x04];
    uint16_t el_mask = *(const uint16_t *)(r + 0x06);
    if (el_mod <= 2 && el_mask != 0 && el_mask != 0xFFFF) {
        int ec = __builtin_popcount((unsigned)el_mask);
        int mult = (el_mod == 0 ? 75 : el_mod == 1 ? 50 : 30);
        sc += ec * (strat == 2 ? mult + 25 : mult) + (role == ROLE_TANK ? 50 : 0);
    }
    if (spec == 4) sc += 250 + ((role == ROLE_SPEED || role == ROLE_NINJA || role == ROLE_MONK) ? 90 : 0); // Sprint Shoes
    else if (spec == 6) sc += (strat == 2 ? 320 : 240) + (role == ROLE_TANK ? 90 : 0);                     // Protect Ring
    else if (spec == 3) sc += 160 + ((role == ROLE_HEALER || role == ROLE_MAGE) ? 60 : 0);                 // Reflect Ring
    else if (spec == 5) sc += 120;
    for (int k = 0; k < 2; k++) {
        uint8_t t = r[k], a = r[2 + k];
        if (t > 5 || a == 0xFF) continue;
        int w = 4;
        if (role == ROLE_TANK) w = (t == 1 ? 9 : t == 3 ? 6 : t == 0 ? 4 : 2);
        else if (role == ROLE_HEALER || role == ROLE_SUPPORT) w = (t == 2 ? 9 : t == 3 ? 8 : t == 4 ? 4 : 2);
        else if (role == ROLE_MAGE) w = (t == 2 ? 10 : t == 3 ? 6 : t == 4 ? 4 : 2);
        else if (role == ROLE_MONK || role == ROLE_DRAGOON) w = (t == 0 ? 9 : (t == 4 || t == 5) ? 6 : 3);
        else if (role == ROLE_WARRIOR) w = (t == 0 ? 8 : t == 2 ? 6 : t == 4 ? 5 : 3);
        else if (role == ROLE_SPEED || role == ROLE_NINJA) w = ((t == 4 || t == 5) ? 8 : t == 0 ? 5 : 3);
        sc += a * w;
    }
    return sc;
}

struct UndoSnapshot {
    uint16_t items[320];
    uint32_t materia[200];
    uint8_t party_ids[3];
    int np;
    uint8_t wpn[3], arm[3], acc[3];
    uint32_t cmat[3][16];
};
UndoSnapshot g_undo;

struct SavedBuild {
    uint32_t magic;
    uint8_t valid;
    uint8_t np;
    uint8_t cid[3];
    uint8_t wpn[3];
    uint8_t arm[3];
    uint8_t acc[3];
    uint8_t mat_id[3][16];
};
SavedBuild g_builds[2] = {};
constexpr uint32_t k_build_magic = 0x31444C42u;   // "BLD1"

std::string builds_path() {
    if (basedir[0]) return std::string(basedir) + "/companion_builds.bin";
    return "companion_builds.bin";
}

void ensure_builds_loaded() {
    if (g_builds_loaded) return;
    g_builds_loaded = true;
    FILE *f = fopen(builds_path().c_str(), "rb");
    if (!f) return;
    if (std::fread(g_builds, sizeof g_builds, 1, f) == 1) {
        for (int i = 0; i < 2; i++) {
            g_build_saved[i] = (g_builds[i].magic == k_build_magic && g_builds[i].valid == 1);
        }
    }
    std::fclose(f);
}

void persist_builds() {
    FILE *f = fopen(builds_path().c_str(), "wb");
    if (!f) return;
    std::fwrite(g_builds, sizeof g_builds, 1, f);
    std::fclose(f);
}

void save_undo(const savemap *sm) {
    std::memcpy(g_undo.items, sm->items, sizeof g_undo.items);
    std::memcpy(g_undo.materia, sm->materia, sizeof g_undo.materia);
    g_undo.np = 0;
    for (int s = 0; s < 3; s++) {
        unsigned cid = (unsigned char)sm->party_members[s];
        if (cid >= 9) continue;
        int p = g_undo.np++;
        g_undo.party_ids[p] = (uint8_t)cid;
        const savemap_char &c = sm->chars[cid];
        g_undo.wpn[p] = (uint8_t)c.equipped_weapon;
        g_undo.arm[p] = (uint8_t)c.equipped_armor;
        g_undo.acc[p] = (uint8_t)c.field_1E;
        std::memcpy(g_undo.cmat[p], c.equipped_materia, sizeof g_undo.cmat[p]);
    }
    g_has_undo = (g_undo.np > 0);
}

void set_opt_status(const char *msg) {
    g_opt_msg = msg ? msg : "";
    g_opt_seq++;
    show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "%s", g_opt_msg.c_str());
    std::fprintf(stderr, "[companion] opt: %s\n", g_opt_msg.c_str());
}

void undo_optimize() {
    if (!g_has_undo || !ff7_externals.savemap) {
        set_opt_status("Nada que deshacer");
        return;
    }
    struct game_mode *gm = getmode_cached();
    const int mode = gm ? (int)gm->driver_mode : -1;
    if (mode != MODE_FIELD && mode != MODE_WORLDMAP) {
        set_opt_status("Solo en campo o mapa");
        return;
    }
    savemap *sm = ff7_externals.savemap;
    std::memcpy(sm->items, g_undo.items, sizeof g_undo.items);
    std::memcpy(sm->materia, g_undo.materia, sizeof g_undo.materia);
    for (int p = 0; p < g_undo.np; p++) {
        unsigned cid = g_undo.party_ids[p];
        if (cid >= 9) continue;
        savemap_char &c = sm->chars[cid];
        c.equipped_weapon = (char)g_undo.wpn[p];
        c.equipped_armor = (char)g_undo.arm[p];
        c.field_1E = (char)g_undo.acc[p];
        std::memcpy(c.equipped_materia, g_undo.cmat[p], sizeof c.equipped_materia);
    }
    g_has_undo = false;
    set_opt_status("Cambio deshecho");
}

void save_build(int slot) {
    if (slot < 0 || slot > 1 || !ff7_externals.savemap) return;
    savemap *sm = ff7_externals.savemap;
    SavedBuild b = {};
    b.magic = k_build_magic;
    b.valid = 1;
    for (int s = 0; s < 3; s++) {
        unsigned cid = (unsigned char)sm->party_members[s];
        if (cid >= 9) continue;
        int p = b.np++;
        b.cid[p] = (uint8_t)cid;
        const savemap_char &c = sm->chars[cid];
        b.wpn[p] = (uint8_t)c.equipped_weapon;
        b.arm[p] = (uint8_t)c.equipped_armor;
        b.acc[p] = (uint8_t)c.field_1E;
        for (int k = 0; k < 16; k++) {
            uint32_t m = c.equipped_materia[k];
            b.mat_id[p][k] = (m == 0xFFFFFFFFu) ? 0xFF : (uint8_t)(m & 0xFFu);
        }
    }
    if (b.np == 0) return;
    g_builds[slot] = b;
    g_build_saved[slot] = true;
    persist_builds();
    set_opt_status(slot == 0 ? "Build 1 guardada" : "Build 2 guardada");
}

void load_build(int slot) {
    ensure_builds_loaded();
    if (slot < 0 || slot > 1 || !g_build_saved[slot] || !ff7_externals.savemap ||
        !ff7_externals.weapon_data_array || !ff7_externals.armor_data_array) {
        show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Build vacia");
        return;
    }
    struct game_mode *gm = getmode_cached();
    const int mode = gm ? (int)gm->driver_mode : -1;
    if (mode != MODE_FIELD && mode != MODE_WORLDMAP) {
        show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Solo en campo o mapa");
        return;
    }
    savemap *sm = ff7_externals.savemap;
    const SavedBuild &b = g_builds[slot];
    const uint8_t *wdata = (const uint8_t *)ff7_externals.weapon_data_array;
    const uint8_t *adata = (const uint8_t *)ff7_externals.armor_data_array;

    int np = 0;
    unsigned pids[3];
    for (int s = 0; s < 3; s++) {
        unsigned cid = (unsigned char)sm->party_members[s];
        if (cid < 9) pids[np++] = cid;
    }
    if (np == 0) return;

    uint16_t w_items[320];
    std::memcpy(w_items, sm->items, sizeof w_items);
    uint32_t w_mat[200];
    std::memcpy(w_mat, sm->materia, sizeof w_mat);
    uint8_t new_wpn[3], new_arm[3], new_acc[3];
    uint32_t new_cmat[3][16];
    for (int p = 0; p < np; p++) {
        const savemap_char &c = sm->chars[pids[p]];
        new_wpn[p] = (uint8_t)c.equipped_weapon;
        new_arm[p] = (uint8_t)c.equipped_armor;
        new_acc[p] = (uint8_t)c.field_1E;
        std::memcpy(new_cmat[p], c.equipped_materia, sizeof new_cmat[p]);
    }

    // Pool equipment from inventory + active party
    std::map<unsigned, int> eq_pool;
    for (int i = 0; i < 320; i++) {
        uint16_t w = w_items[i];
        if (w == 0xFFFF) continue;
        unsigned id = w & 0x1FF, qty = w >> 9;
        if (id >= 128 && id < 320 && qty > 0) eq_pool[id] += (int)qty;
    }
    for (int p = 0; p < np; p++) {
        if (new_wpn[p] < 128) eq_pool[128u + new_wpn[p]]++;
        if (new_arm[p] < 32)  eq_pool[256u + new_arm[p]]++;
        if (new_acc[p] < 32)  eq_pool[288u + new_acc[p]]++;
    }

    // Match active party member to saved build entry (by char ID, else by slot index)
    int matched_b[3] = { -1, -1, -1 };
    for (int p = 0; p < np; p++) {
        for (int k = 0; k < b.np; k++) if (b.cid[k] == pids[p]) { matched_b[p] = k; break; }
        if (matched_b[p] < 0 && p < b.np) matched_b[p] = p;
    }

    for (int p = 0; p < np; p++) {
        int bi = matched_b[p];
        unsigned cid = pids[p];
        // Weapon
        bool w_ok = false;
        if (bi >= 0 && b.wpn[bi] < 128 && eq_pool[128u + b.wpn[bi]] > 0) {
            uint16_t eqm = *(const uint16_t *)(wdata + 0x2Cu * b.wpn[bi] + 0x0E);
            if (eqm & (1u << cid)) { new_wpn[p] = b.wpn[bi]; eq_pool[128u + b.wpn[bi]]--; w_ok = true; }
        }
        if (!w_ok && new_wpn[p] < 128 && eq_pool[128u + new_wpn[p]] > 0) eq_pool[128u + new_wpn[p]]--;
        // Armor
        bool a_ok = false;
        if (bi >= 0 && b.arm[bi] < 32 && eq_pool[256u + b.arm[bi]] > 0) {
            uint16_t eqm = *(const uint16_t *)(adata + 0x24u * b.arm[bi] + 0x12);
            if (eqm & (1u << cid)) { new_arm[p] = b.arm[bi]; eq_pool[256u + b.arm[bi]]--; a_ok = true; }
        }
        if (!a_ok && new_arm[p] < 32 && eq_pool[256u + new_arm[p]] > 0) eq_pool[256u + new_arm[p]]--;
        // Accessory
        if (bi >= 0 && b.acc[bi] < 32 && eq_pool[288u + b.acc[bi]] > 0) {
            new_acc[p] = b.acc[bi]; eq_pool[288u + b.acc[bi]]--;
        } else if (bi >= 0 && b.acc[bi] == 0xFF) {
            new_acc[p] = 0xFF;
        } else if (new_acc[p] < 32 && eq_pool[288u + new_acc[p]] > 0) {
            eq_pool[288u + new_acc[p]]--;
        } else {
            new_acc[p] = 0xFF;
        }
    }

    // Write remaining equipment back safely
    std::map<unsigned, int> rem = eq_pool;
    for (int i = 0; i < 320; i++) {
        uint16_t w = w_items[i];
        if (w == 0xFFFF) continue;
        unsigned id = w & 0x1FF;
        if (id < 128 || id >= 320) continue;
        int cnt = rem[id];
        if (cnt <= 0) w_items[i] = 0xFFFF;
        else { int put = std::min(cnt, 99); w_items[i] = (uint16_t)((put << 9) | (id & 0x1FF)); rem[id] -= put; }
    }
    for (auto &kv : rem) {
        while (kv.second > 0) {
            int fslot = -1;
            for (int i = 0; i < 320; i++) if (w_items[i] == 0xFFFF) { fslot = i; break; }
            if (fslot < 0) { show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Inventario lleno"); return; }
            int put = std::min(kv.second, 99);
            w_items[fslot] = (uint16_t)((put << 9) | (kv.first & 0x1FF));
            kv.second -= put;
        }
    }

    // Pool and reassign materia by exact saved slot IDs (highest AP copy first)
    std::vector<uint32_t> pool;
    pool.reserve(248);
    for (int i = 0; i < 200; i++) if (w_mat[i] != 0xFFFFFFFFu && (w_mat[i] & 0xFFu) < 96u) pool.push_back(w_mat[i]);
    for (int p = 0; p < np; p++) {
        for (int s = 0; s < 16; s++) {
            if (new_cmat[p][s] != 0xFFFFFFFFu && (new_cmat[p][s] & 0xFFu) < 96u) pool.push_back(new_cmat[p][s]);
            new_cmat[p][s] = 0xFFFFFFFFu;
        }
    }
    const size_t total_before = pool.size();
    std::stable_sort(pool.begin(), pool.end(), [](uint32_t a, uint32_t b) { return (a >> 8) > (b >> 8); });
    for (int p = 0; p < np; p++) {
        int bi = matched_b[p];
        if (bi < 0) continue;
        const uint8_t *ws = wdata + 0x2Cu * new_wpn[p] + 0x1C;
        const uint8_t *as = adata + 0x24u * new_arm[p] + 0x09;
        for (int s = 0; s < 16; s++) {
            bool has_slot = (s < 8) ? (ws[s] != 0) : (as[s - 8] != 0);
            uint8_t want = b.mat_id[bi][s];
            if (!has_slot || want >= 96) continue;
            for (auto it = pool.begin(); it != pool.end(); ++it) {
                if ((*it & 0xFFu) == want) { new_cmat[p][s] = *it; pool.erase(it); break; }
            }
        }
    }
    size_t placed = 0;
    for (int p = 0; p < np; p++) for (int s = 0; s < 16; s++) if (new_cmat[p][s] != 0xFFFFFFFFu) placed++;
    if (pool.size() > 200 || placed + pool.size() != total_before) {
        show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Sin espacio en inventario");
        return;
    }
    for (int i = 0; i < 200; i++) w_mat[i] = i < (int)pool.size() ? pool[i] : 0xFFFFFFFFu;

    save_undo(sm);
    std::memcpy(sm->items, w_items, sizeof w_items);
    std::memcpy(sm->materia, w_mat, sizeof w_mat);
    for (int p = 0; p < np; p++) {
        savemap_char &c = sm->chars[pids[p]];
        c.equipped_weapon = (char)new_wpn[p];
        c.equipped_armor = (char)new_arm[p];
        c.field_1E = (char)new_acc[p];
        std::memcpy(c.equipped_materia, new_cmat[p], sizeof c.equipped_materia);
    }
    show_popup_msg(TEXTCOLOR_LIGHT_BLUE, slot == 0 ? "Build 1 cargada" : "Build 2 cargada");
}

void optimize_party(int cmd) {
    if (!ff7_externals.savemap || !ff7_externals.weapon_data_array ||
        !ff7_externals.armor_data_array || !ff7_externals.kernel_1to9_sections) return;
    struct game_mode *gm = getmode_cached();
    const int mode = gm ? (int)gm->driver_mode : -1;
    if (mode != MODE_FIELD && mode != MODE_WORLDMAP) {
        show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Solo en campo o mapa");
        return;
    }
    savemap *sm = ff7_externals.savemap;
    const int strat = (cmd >= 13) ? 2 : (cmd >= 10) ? 1 : 0;   // 0 balanced, 1 farm AP, 2 boss
    const int sub = (cmd - 7) % 3;                              // 0 all, 1 equip, 2 materia
    const bool opt_equip = (sub == 0 || sub == 1);
    const bool opt_materia = (sub == 0 || sub == 2);
    const uint8_t *wdata = (const uint8_t *)ff7_externals.weapon_data_array;
    const uint8_t *adata = (const uint8_t *)ff7_externals.armor_data_array;
    const uint8_t *acdata = (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[7];
    const uint8_t *mdata = (const uint8_t *)(char *)ff7_externals.kernel_1to9_sections[8];

    int pslots[3], np = 0;
    unsigned pids[3];
    for (int s = 0; s < 3; s++) {
        unsigned cid = (unsigned char)sm->party_members[s];
        if (cid < 9) { pslots[np] = s; pids[np] = cid; np++; }
    }
    if (np == 0) return;

    // Working copies for atomic commit
    uint16_t w_items[320];
    std::memcpy(w_items, sm->items, sizeof w_items);
    uint32_t w_mat[200];
    std::memcpy(w_mat, sm->materia, sizeof w_mat);
    uint8_t new_wpn[3], new_arm[3], new_acc[3];
    uint32_t new_cmat[3][16];
    for (int p = 0; p < np; p++) {
        const savemap_char &c = sm->chars[pids[p]];
        new_wpn[p] = (uint8_t)c.equipped_weapon;
        new_arm[p] = (uint8_t)c.equipped_armor;
        new_acc[p] = (uint8_t)c.field_1E;
        std::memcpy(new_cmat[p], c.equipped_materia, sizeof new_cmat[p]);
    }

    if (opt_equip) {
        // Pool all equipment from inventory + active party
        std::map<unsigned, int> eq_pool;
        for (int i = 0; i < 320; i++) {
            uint16_t w = w_items[i];
            if (w == 0xFFFF) continue;
            unsigned id = w & 0x1FF, qty = w >> 9;
            if (id >= 128 && id < 320 && qty > 0) eq_pool[id] += (int)qty;
        }
        for (int p = 0; p < np; p++) {
            if (new_wpn[p] < 128) eq_pool[128u + new_wpn[p]]++;
            if (new_arm[p] < 32)  eq_pool[256u + new_arm[p]]++;
            if (new_acc[p] < 32)  eq_pool[288u + new_acc[p]]++;
        }

        // Pick best weapon, armor, and accessory for each active party member
        for (int p = 0; p < np; p++) {
            unsigned cid = pids[p];
            int best_w = -1, best_ws = -999999;
            for (auto &kv : eq_pool) {
                if (kv.second <= 0 || kv.first < 128 || kv.first >= 256) continue;
                unsigned wid = kv.first - 128;
                int sc = score_weapon(wdata + 0x2Cu * wid, cid, strat);
                if (sc > best_ws) { best_ws = sc; best_w = (int)wid; }
            }
            if (best_w >= 0) { new_wpn[p] = (uint8_t)best_w; eq_pool[128u + best_w]--; }
            else if (new_wpn[p] < 128 && eq_pool[128u + new_wpn[p]] > 0) { eq_pool[128u + new_wpn[p]]--; }

            int best_a = -1, best_as = -999999;
            for (auto &kv : eq_pool) {
                if (kv.second <= 0 || kv.first < 256 || kv.first >= 288) continue;
                unsigned aid = kv.first - 256;
                int sc = score_armor(adata + 0x24u * aid, cid, strat);
                if (sc > best_as) { best_as = sc; best_a = (int)aid; }
            }
            if (best_a >= 0) { new_arm[p] = (uint8_t)best_a; eq_pool[256u + best_a]--; }
            else if (new_arm[p] < 32 && eq_pool[256u + new_arm[p]] > 0) { eq_pool[256u + new_arm[p]]--; }

            int best_ac = -1, best_acs = 0;   // only equip accessory if positive value
            if (acdata) {
                for (auto &kv : eq_pool) {
                    if (kv.second <= 0 || kv.first < 288 || kv.first >= 320) continue;
                    unsigned acid = kv.first - 288;
                    int sc = score_accessory(acdata + 0x10u * acid, cid, strat);
                    if (sc > best_acs) { best_acs = sc; best_ac = (int)acid; }
                }
            }
            if (best_ac >= 0) { new_acc[p] = (uint8_t)best_ac; eq_pool[288u + best_ac]--; }
            else new_acc[p] = 0xFF;
        }

        // Write updated equipment counts back into w_items without touching consumables (id < 128)
        std::map<unsigned, int> rem = eq_pool;
        for (int i = 0; i < 320; i++) {
            uint16_t w = w_items[i];
            if (w == 0xFFFF) continue;
            unsigned id = w & 0x1FF;
            if (id < 128 || id >= 320) continue;
            int cnt = rem[id];
            if (cnt <= 0) { w_items[i] = 0xFFFF; }
            else {
                int put = std::min(cnt, 99);
                w_items[i] = (uint16_t)((put << 9) | (id & 0x1FF));
                rem[id] -= put;
            }
        }
        for (auto &kv : rem) {
            while (kv.second > 0) {
                int slot = -1;
                for (int i = 0; i < 320; i++) if (w_items[i] == 0xFFFF) { slot = i; break; }
                if (slot < 0) { show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Inventario lleno"); return; }
                int put = std::min(kv.second, 99);
                w_items[slot] = (uint16_t)((put << 9) | (kv.first & 0x1FF));
                kv.second -= put;
            }
        }

        // If keeping manual materia (Solo equipo), return any materia that no longer fits in the new gear
        if (!opt_materia) {
            for (int p = 0; p < np; p++) {
                const uint8_t *ws = wdata + 0x2Cu * new_wpn[p] + 0x1C;
                const uint8_t *as = adata + 0x24u * new_arm[p] + 0x09;
                for (int s = 0; s < 16; s++) {
                    bool has_slot = (s < 8) ? (ws[s] != 0) : (as[s - 8] != 0);
                    if (!has_slot && new_cmat[p][s] != 0xFFFFFFFFu) {
                        int free_m = -1;
                        for (int k = 0; k < 200; k++) if (w_mat[k] == 0xFFFFFFFFu) { free_m = k; break; }
                        if (free_m < 0) { show_popup_msg(TEXTCOLOR_LIGHT_BLUE, "Inventario de materias lleno"); return; }
                        w_mat[free_m] = new_cmat[p][s];
                        new_cmat[p][s] = 0xFFFFFFFFu;
                    }
                }
            }
        }
    }

    if (opt_materia) {
        // Gather every materia from inventory + the 3 active party members (exact u32 preserved)
        std::vector<uint32_t> pool;
        pool.reserve(248);
        for (int i = 0; i < 200; i++) {
            if (w_mat[i] != 0xFFFFFFFFu && (w_mat[i] & 0xFFu) < 96u) pool.push_back(w_mat[i]);
        }
        for (int p = 0; p < np; p++) {
            for (int s = 0; s < 16; s++) {
                if (new_cmat[p][s] != 0xFFFFFFFFu && (new_cmat[p][s] & 0xFFu) < 96u) pool.push_back(new_cmat[p][s]);
                new_cmat[p][s] = 0xFFFFFFFFu;
            }
        }
        const size_t total_before = pool.size();
        // Sort pool: Farm AP prefers unmastered materias (nx > 0) first; others prefer highest AP!
        std::stable_sort(pool.begin(), pool.end(), [&](uint32_t a, uint32_t b) {
            if (strat == 1) {
                long nxa = -2, nxb = -2;
                materia_level(mdata, a & 0xFFu, a >> 8, nullptr, &nxa);
                materia_level(mdata, b & 0xFFu, b >> 8, nullptr, &nxb);
                bool ua = (nxa > 0), ub = (nxb > 0);
                if (ua != ub) return ua;
            }
            return (a >> 8) > (b >> 8);
        });

        auto has_mat = [&](unsigned id) -> bool {
            for (uint32_t m : pool) if ((m & 0xFFu) == id) return true;
            return false;
        };
        auto peek_lv = [&](unsigned id) -> int {
            for (uint32_t m : pool) if ((m & 0xFFu) == id) return materia_level(mdata, id, m >> 8);
            return 0;
        };
        auto take_mat = [&](unsigned id) -> uint32_t {
            for (auto it = pool.begin(); it != pool.end(); ++it) {
                if ((*it & 0xFFu) == id) { uint32_t v = *it; pool.erase(it); return v; }
            }
            return 0xFFFFFFFFu;
        };

        struct LinkSlot { int p; int s0; bool arm; bool used; };
        std::vector<LinkSlot> links;
        bool avail[3][16] = {};
        for (int p = 0; p < np; p++) {
            const uint8_t *ws = wdata + 0x2Cu * new_wpn[p] + 0x1C;
            const uint8_t *as = adata + 0x24u * new_arm[p] + 0x09;
            for (int s = 0; s < 8; s++) avail[p][s] = (ws[s] != 0);
            for (int s = 0; s < 8; s++) avail[p][8 + s] = (as[s] != 0);
            for (int k = 0; k < 4; k++) {
                if ((ws[k * 2] == 2 || ws[k * 2] == 6) && (ws[k * 2 + 1] == 3 || ws[k * 2 + 1] == 7))
                    links.push_back({ p, k * 2, false, false });
                if ((as[k * 2] == 2 || as[k * 2] == 6) && (as[k * 2 + 1] == 3 || as[k * 2 + 1] == 7))
                    links.push_back({ p, 8 + k * 2, true, false });
            }
        }

        // Helper: rank active party slot 0..np-1 matching a prioritized list of character IDs (Lore roles)
        auto link_free = [&](const LinkSlot &lk) -> bool {
            return !lk.used && avail[lk.p][lk.s0] && avail[lk.p][lk.s0 + 1];
        };
        auto is_in_free_link = [&](int p, int s) -> bool {
            for (const auto &lk : links) {
                if (link_free(lk) && lk.p == p && (s == lk.s0 || s == lk.s0 + 1)) return true;
            }
            return false;
        };
        auto mark_links_using = [&](int p, int s) {
            for (auto &lk : links) {
                if (lk.p == p && (s == lk.s0 || s == lk.s0 + 1)) lk.used = true;
            }
        };
        auto best_party_for = [&](const int *cid_order, int n_order, bool need_link, int pref_arm) -> int {
            for (int oi = 0; oi < n_order; oi++) {
                for (int p = 0; p < np; p++) {
                    if ((int)pids[p] != cid_order[oi]) continue;
                    if (need_link) {
                        for (const auto &lk : links) {
                            if (link_free(lk) && lk.p == p && (pref_arm < 0 || (lk.arm ? 1 : 0) == pref_arm)) return p;
                        }
                    } else {
                        for (int s = 0; s < 16; s++) if (avail[p][s]) return p;
                    }
                }
            }
            return -1;
        };

        // Lore preference lists (character IDs: 0 Cloud, 1 Barret, 2 Tifa, 3 Aeris, 4 Red, 5 Yuffie, 6 Cait, 7 Vincent, 8 Cid)
        const int lore_morph[]   = { 5, 0, 2, 8, 4, 1, 7, 6, 3 };   // Yuffie first (Conformer full Morph dmg!)
        const int lore_healer[]  = { 3, 6, 4, 7, 0, 5, 1, 8, 2 };   // Aeris > Cait > Red > Vincent
        const int lore_tank[]    = { 1, 8, 0, 2, 4, 6, 5, 7, 3 };   // Barret > Cid > Cloud
        const int lore_phys[]    = { 2, 0, 8, 5, 1, 4, 7, 6, 3 };   // Tifa > Cloud > Cid > Yuffie
        const int lore_mage[]    = { 7, 3, 6, 0, 4, 5, 8, 1, 2 };   // Vincent > Aeris > Cait > Cloud
        const int lore_ninja[]   = { 5, 4, 2, 0, 7, 8, 1, 6, 3 };   // Yuffie > Red > Tifa
        const int lore_speed[]   = { 4, 5, 3, 2, 0, 6, 7, 8, 1 };   // Red > Yuffie > Aeris > Tifa

        int link_rr = 0;
        auto place_link = [&](unsigned sup_id, const unsigned *partners, int npart, int pref_arm,
                              const int *lore_pref = nullptr, int n_lore = 0) -> bool {
            if (!has_mat(sup_id)) return false;
            unsigned chosen_p = 0xFF;
            for (int i = 0; i < npart; i++) if (has_mat(partners[i])) { chosen_p = partners[i]; break; }
            if (chosen_p == 0xFF) return false;
            int idx = -1;
            // First try lore-preferred character with preferred arm/wpn, then lore-preferred any link, then round-robin
            if (lore_pref && n_lore > 0) {
                for (int pass = 0; pass < 2 && idx < 0; pass++) {
                    int want_p = best_party_for(lore_pref, n_lore, true, pass == 0 ? pref_arm : -1);
                    if (want_p < 0) continue;
                    for (size_t i = 0; i < links.size(); i++) {
                        if (!link_free(links[i]) || links[i].p != want_p) continue;
                        if (pass == 0 && pref_arm >= 0 && (links[i].arm ? 1 : 0) != pref_arm) continue;
                        idx = (int)i;
                        break;
                    }
                }
            }
            for (int pass = 0; pass < 2 && idx < 0; pass++) {
                for (int off = 0; off < np && idx < 0; off++) {
                    int want_p = (link_rr + off) % np;
                    for (size_t i = 0; i < links.size(); i++) {
                        if (!link_free(links[i]) || links[i].p != want_p) continue;
                        if (pass == 0 && pref_arm >= 0 && (links[i].arm ? 1 : 0) != pref_arm) continue;
                        idx = (int)i;
                        break;
                    }
                }
            }
            if (idx < 0) return false;
            uint32_t m1 = take_mat(sup_id), m2 = take_mat(chosen_p);
            links[idx].used = true;
            new_cmat[links[idx].p][links[idx].s0] = m1;
            new_cmat[links[idx].p][links[idx].s0 + 1] = m2;
            avail[links[idx].p][links[idx].s0] = false;
            avail[links[idx].p][links[idx].s0 + 1] = false;
            link_rr = (links[idx].p + 1) % np;
            return true;
        };

        int rr = 0;
        auto put_single = [&](uint32_t mat_val, int prefer_p = -1, bool avoid_links = false) -> bool {
            auto try_char = [&](int p, bool skip_links) -> bool {
                for (int s = 0; s < 16; s++) {
                    if (!avail[p][s]) continue;
                    if (skip_links && is_in_free_link(p, s)) continue;
                    new_cmat[p][s] = mat_val;
                    avail[p][s] = false;
                    mark_links_using(p, s);
                    return true;
                }
                return false;
            };
            if (prefer_p >= 0 && prefer_p < np) {
                if (avoid_links && try_char(prefer_p, true)) return true;
                if (try_char(prefer_p, false)) return true;
            }
            for (int pass = (avoid_links ? 0 : 1); pass < 2; pass++) {
                for (int off = 0; off < np; off++) {
                    int p = (rr + off) % np;
                    if (try_char(p, pass == 0)) {
                        rr = (p + 1) % np;
                        return true;
                    }
                }
            }
            return false;
        };

        // MANDATORY PRIORITY (ALL strategies): Morph (id 40) MUST always be equipped on an active party member!
        // Prefer Yuffie (Conformer = full Morph damage), linking Added Cut + Morph if available, else an unlinked slot.
        if (has_mat(40)) {
            const unsigned p_morph_only[] = { 40 };
            if (!place_link(33, p_morph_only, 1, 0, lore_morph, 9)) {
                int mp_slot = best_party_for(lore_morph, 9, false, -1);
                uint32_t mv = take_mat(40);
                if (!put_single(mv, mp_slot, true)) pool.push_back(mv);
            }
        }

        // Phase 1: Best linked combos routed by canonical Lore Role
        const unsigned p_final[]   = { 84, 55, 70, 53 };
        const unsigned p_all_h[]   = { 53 };
        const unsigned p_all_bar[] = { 62 };
        const unsigned p_all_tim[] = { 65, 54 };
        const unsigned p_addeff[]  = { 86, 65, 56, 58, 60, 68, 74, 69, 57 };
        const unsigned p_elem[]    = { 87, 82, 69, 84, 83, 80, 76, 75, 77, 78, 49, 50, 52, 51, 60, 74 };
        const unsigned p_quad[]    = { 88, 72, 64, 69, 85, 81, 61, 49, 50, 52 };
        const unsigned p_hpabs[]   = { 89, 48, 90, 72, 64, 41, 88, 81, 49, 52, 50 };
        const unsigned p_mpabs[]   = { 89, 72, 64, 73, 88, 49, 50, 52 };
        const unsigned p_addcut[]  = { 41, 36, 15, 14, 64, 49 };
        const unsigned p_stealw[]  = { 14, 15, 41, 64, 49, 50, 52 };
        const unsigned p_mpturb[]  = { 89, 88, 72, 64, 69, 85, 81, 76, 75, 77 };
        const unsigned p_mcount[]  = { 89, 72, 64, 70, 53, 55, 49 };
        const unsigned p_count[]   = { 43, 41, 36 };
        const unsigned p_sneak[]   = { 86, 89, 62, 65, 36, 56 };
        const unsigned p_all_atk[] = { 49, 50, 52, 51, 60, 61, 68, 54, 53, 62, 65 };

        place_link(32, p_final,   4, -1, lore_tank,   9);                        // Final Attack + Phoenix (Tank/Surv)
        place_link(23, p_all_h,   1, -1, lore_healer, 9);                        // All + Restore (Aeris/Healer)
        place_link(23, p_all_bar, 1, -1, lore_tank,   9);                        // All + Barrier (Barret/Tank)
        place_link(23, p_all_tim, 2, -1, lore_speed,  9);                        // All + Time / Heal (Red/Speed/Healer)
        while (place_link(30, p_addeff, 9, 1, lore_mage,  9)) {}                 // Added Effect (Vincent/Armor)
        while (place_link(29, p_elem, 16, peek_lv(29) >= 2 ? 1 : 0,
                          peek_lv(29) >= 2 ? lore_tank : lore_phys, 9)) {}       // Elemental (Tank Armor / DPS Weapon)
        while (place_link(35, p_quad,   10, -1, lore_mage,   9)) {}              // Quadra Magic (Vincent/Aeris)
        while (place_link(28, p_hpabs,  11, -1, lore_phys,   9)) {}              // HP Absorb (Cloud/Tifa/Cid)
        while (place_link(27, p_mpabs,   8, -1, lore_healer, 9)) {}              // MP Absorb (Aeris/Vincent)
        while (place_link(33, p_addcut,  6, -1, lore_phys,   9)) {}              // Added Cut (Tifa/Cloud/Cid)
        while (place_link(34, p_stealw,  7, -1, lore_ninja,  9)) {}              // Steal as Well (Yuffie/Red)
        while (place_link(26, p_mpturb, 10, -1, lore_mage,   9)) {}              // MP Turbo (Vincent/Aeris)
        while (place_link(25, p_mcount,  7, -1, lore_healer, 9)) {}              // Magic Counter (Aeris/Vincent)
        while (place_link(24, p_count,   3, -1, lore_tank,   9)) {}              // Counter (Barret/Tifa)
        while (place_link(31, p_sneak,   6, -1, lore_ninja,  9)) {}              // Sneak Attack (Yuffie/Red)
        while (place_link(23, p_all_atk,11, -1, lore_mage,   9)) {}              // Remaining All + Magic

        // Phase 2: Fill remaining slots with Lore-matched standalone materias
        auto lore_for_mat = [&](unsigned id) -> int {
            if (id == 11) {   // Long Range: prefer melee back-row, never Barret(1)/Yuffie(5)/Vincent(7)
                for (int p = 0; p < np; p++) {
                    unsigned c = pids[p];
                    if (c != 1 && c != 5 && c != 7 && (unsigned char)sm->chars[c].field_20 == 0xFE) return p;
                }
                const int melee[] = { 2, 0, 8, 4, 3, 6 };
                return best_party_for(melee, 6, false, -1);
            }
            switch (id) {
            case 53: case 70: case 55: case 54: case 0: case 19: case 73:
                return best_party_for(lore_healer, 9, false, -1);
            case 16: case 1: case 62: case 71: case 13:
                return best_party_for(lore_tank, 9, false, -1);
            case 15: case 14: case 41: case 12: case 21: case 48:
                return best_party_for(lore_phys, 9, false, -1);
            case 36: case 39: case 4: case 10: case 37: case 40:
                return best_party_for(lore_ninja, 9, false, -1);
            case 65: case 2: case 44: case 56: case 42:
                return best_party_for(lore_speed, 9, false, -1);
            case 72: case 64: case 69: case 68: case 60: case 61: case 3: case 57: case 58: case 20: case 90:
            case 74: case 75: case 76: case 77: case 78: case 79: case 80: case 81: case 82: case 83: case 84:
            case 85: case 86: case 87: case 88: case 89:
                return best_party_for(lore_mage, 9, false, -1);
            default:
                return -1;
            }
        };
        if (strat == 1) {
            // Farm AP: fill remaining slots with unmastered materias first (excluding traps)
            for (auto it = pool.begin(); it != pool.end(); ) {
                unsigned id = *it & 0xFFu;
                long nx = -2;
                materia_level(mdata, id, *it >> 8, nullptr, &nx);
                if (nx > 0 && id != 18 && id != 17 && id != 7 && id != 8 && id != 9) {
                    uint32_t mv = *it;
                    if (put_single(mv, lore_for_mat(id))) { it = pool.erase(it); continue; }
                }
                ++it;
            }
        }
        const unsigned prio_boss[] = {
            44, 55, 70, 53, 62, 65, 54, 1, 0, 16, 21, 19, 20, 73, 48, 90,
            15, 14, 12, 13, 11, 71, 72, 64, 69, 89, 88, 86, 84, 87, 85, 81, 82, 83, 80, 79,
            10, 68, 61, 76, 75, 77, 78, 74, 49, 50, 52, 51, 60, 2, 3, 4, 36, 37, 41, 56, 57, 58, 43
        };
        const unsigned prio_std[] = {
            44, 21, 19, 20, 15, 14, 12, 73, 48, 90,
            55, 70, 53, 54, 65, 62, 1, 0, 16, 13, 11, 10,
            72, 64, 69, 89, 88, 86, 84, 87, 85, 81, 82, 83, 80, 79, 71, 68, 61, 76, 75, 77, 78, 74,
            49, 50, 52, 51, 60, 2, 3, 4, 5, 6, 36, 37, 41, 56, 57, 58, 43, 39, 42, 59
        };
        const unsigned *prio = (strat == 2) ? prio_boss : prio_std;
        const size_t nprio = (strat == 2) ? (sizeof prio_boss / sizeof prio_boss[0]) : (sizeof prio_std / sizeof prio_std[0]);
        for (size_t pi = 0; pi < nprio; pi++) {
            unsigned id = prio[pi];
            while (has_mat(id)) {
                int pref = lore_for_mat(id);
                uint32_t mv = take_mat(id);
                if (!put_single(mv, pref)) { pool.push_back(mv); break; }
            }
        }

        // Strict conservation check
        size_t placed = 0;
        for (int p = 0; p < np; p++) for (int s = 0; s < 16; s++) if (new_cmat[p][s] != 0xFFFFFFFFu) placed++;
        if (pool.size() > 200 || placed + pool.size() != total_before) {
            std::fprintf(stderr, "[companion] opt conservation abort: placed=%zu pool=%zu before=%zu\n", placed, pool.size(), total_before);
            set_opt_status("Sin espacio en inventario");
            return;
        }
        for (int i = 0; i < 200; i++) w_mat[i] = i < (int)pool.size() ? pool[i] : 0xFFFFFFFFu;
    }

    // Save Undo snapshot before committing atomically to savemap
    save_undo(sm);
    std::memcpy(sm->items, w_items, sizeof w_items);
    std::memcpy(sm->materia, w_mat, sizeof w_mat);
    for (int p = 0; p < np; p++) {
        savemap_char &c = sm->chars[pids[p]];
        c.equipped_weapon = (char)new_wpn[p];
        c.equipped_armor = (char)new_arm[p];
        c.field_1E = (char)new_acc[p];
        std::memcpy(c.equipped_materia, new_cmat[p], sizeof c.equipped_materia);
    }
    const char *tag = strat == 1 ? " (Farm AP)" : strat == 2 ? " (Jefes)" : "";
    char done_msg[96];
    snprintf(done_msg, sizeof done_msg, "%s%s",
             sub == 0 ? "Equipo y materias optimizados" :
             sub == 1 ? "Equipo optimizado" : "Materias optimizadas", tag);
    set_opt_status(done_msg);
}

}  // namespace

// Commands: 1 speed 1x/2x/3x, 2 save state (current slot), 3 load it, 4 random battles on/off,
// 5 battle enhancement on/off, 6 slow motion off/0.5x/0.25x (boosters.cpp),
// 7..9 optimize balanced (all/equip/mat), 10..12 farm AP, 13..15 boss,
// 16 undo, 17/18 save/load build 1, 19/20 save/load build 2.
extern "C" void ff7_companion_frame() {
    ff7_companion_battle_tick();
    ff7_bm_tick();
    ff7_boosters_frame();
    ff7_achievements_frame();
    int cmd = g_command.exchange(0);
    switch (cmd) {
    case 1: case 4: case 5: case 6: ff7_boosters_command(cmd); break;
    case 2: ff7_savestate_request(0, "current"); break;
    case 3: ff7_savestate_request(1, "current"); break;
    case 7: case 8: case 9: case 10: case 11: case 12: case 13: case 14: case 15:
        optimize_party(cmd); break;
    case 16: undo_optimize(); break;
    case 17: save_build(0); break;
    case 18: load_build(0); break;
    case 19: save_build(1); break;
    case 20: load_build(1); break;
    default: break;
    }
    // a fresh snapshot ten times a second is plenty for the panels
    static auto last = std::chrono::steady_clock::time_point{};
    const auto now = std::chrono::steady_clock::now();
    if (now - last < std::chrono::milliseconds(100)) return;
    last = now;
    std::string snap = build_snapshot();
    std::lock_guard<std::mutex> lk(g_snap_lock);
    g_snap.swap(snap);
}

extern "C" int ff7_companion_json(char *out, int cap) {
    std::lock_guard<std::mutex> lk(g_snap_lock);
    if ((int)g_snap.size() >= cap) return snprintf(out, cap, "{\"ready\":0}");
    std::memcpy(out, g_snap.c_str(), g_snap.size() + 1);
    return (int)g_snap.size();
}
