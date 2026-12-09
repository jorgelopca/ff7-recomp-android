package com.ff7recomp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.LruCache;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bestiary artwork loader for combat enemy cards:
 * - Maps FF7's language-independent enemy model ID (battle_actor_vars.formationID) to its
 *   canonical bestiary render (works identically on English, Spanish, and New Threat 2.0 mods).
 * - Downloads crisp 200px transparent WebP/PNG renders on demand over Wi-Fi (Jegged bestiary
 *   for regular enemies, Final Fantasy Fandom API for bosses & variants).
 * - Persists downloaded images in app cache (cacheDir/enemy_art/) so every enemy is fetched
 *   only once and works 100% offline thereafter.
 * - Draws a themed vector/silhouette emblem immediately while loading or when offline.
 */
final class EnemyArt {
    private static final String JEGGED_BASE = "https://jegged.com/img/Games/Final-Fantasy-VII/Bestiary/";
    private static final String FANDOM_API = "https://finalfantasy.fandom.com/api.php";
    private static final long RETRY_MS = 10 * 60 * 1000L;

    private static final LruCache<String, Bitmap> MEM = new LruCache<>(48);
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Long> FAILED = new ConcurrentHashMap<>();
    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2);

    private static final Map<Integer, String> BY_EID = new HashMap<>();
    private static final Map<String, String> JEGGED_BY_NORM = new HashMap<>();

    private static void p(int eid, String spec) {
        BY_EID.put(eid, spec);
        if (spec.startsWith("J:")) {
            String slug = spec.substring(2);
            JEGGED_BY_NORM.put(normKey(slug), slug);
        }
    }

    static {

        p(10,"B:Diamond Weapon"); p(11,"B:Ruby Weapon"); p(12,"B:Ruby Weapon"); p(13,"B:Emerald Weapon");
        p(14,"B:Emerald Weapon"); p(16,"J:MP"); p(17,"J:Guard-Hound"); p(18,"J:Mono-Drive");
        p(19,"J:Grunt"); p(20,"J:1st-Ray"); p(21,"J:Sweeper"); p(22,"B:Guard Scorpion");
        p(23,"J:Grashtrike"); p(24,"J:Rocket-Launcher"); p(25,"J:Whole-Eater"); p(26,"J:Chuse-Tank");
        p(27,"J:Blugu"); p(28,"J:Hedgehog-Pie"); p(29,"J:Smogger"); p(30,"J:Special-Combatant");
        p(31,"J:Blood-Taste"); p(32,"J:Proto-Machinegun"); p(33,"B:Air Buster"); p(34,"J:Vice");
        p(35,"J:Corneos-Lackey"); p(36,"J:Scotch"); p(37,"B:Aps"); p(38,"J:Sahagin");
        p(39,"J:Ceasar"); p(40,"J:Eligor"); p(41,"J:Ghost"); p(42,"J:Cripshay");
        p(43,"J:Deenglow"); p(44,"J:Hell-House"); p(45,"J:Hell-House"); p(46,"J:Aero-Combatant");
        p(47,"J:Aero-Combatant"); p(48,"B:Reno"); p(49,"F:Pyramid"); p(50,"J:Warning-Board");
        p(51,"J:Proto-Machinegun"); p(52,"F:Laser Cannon"); p(53,"J:Hammer-Blaster"); p(54,"J:Hammer-Blaster");
        p(55,"J:Sword-Dance"); p(56,"J:SOLDIER-3rd"); p(57,"J:Mighty-Grunt"); p(58,"J:Mighty-Grunt");
        p(59,"J:Moth-Slasher"); p(60,"J:Marine"); p(61,"J:Brain-Pod"); p(62,"J:Vargid-Police");
        p(63,"J:Zenene"); p(64,"B:Sample:H0512"); p(65,"B:Sample:H0512-opt"); p(66,"B:Hundred Gunner");
        p(67,"B:Heli Gunner"); p(68,"B:Rufus Shinra"); p(69,"B:Dark Nation"); p(70,"B:Heli Gunner");
        p(71,"B:Motor Ball"); p(72,"J:Devil-Ride"); p(73,"J:Custom-Sweeper"); p(74,"J:Kalm-Fang");
        p(75,"J:Prowler"); p(76,"J:Elfadunk"); p(77,"J:Mu"); p(78,"J:Mu");
        p(79,"J:Mandragora"); p(80,"J:Levrikon"); p(81,"J:Midgar-Zolom"); p(82,"J:Madouge");
        p(83,"J:Crawler"); p(84,"J:Ark-Dragon"); p(85,"J:Castanets"); p(86,"J:Zemzelett");
        p(87,"J:Nerosuferoth"); p(88,"J:Hell-Rider-VR2"); p(89,"J:Formula"); p(90,"J:Capparwire");
        p(91,"B:Bottomswell"); p(92,"B:Bottomswell"); p(93,"J:Scrutin-Eye"); p(94,"J:Marine");
        p(95,"B:Jenova∙BIRTH"); p(96,"J:Grangalan"); p(97,"J:Grangalan"); p(98,"J:Grangalan");
        p(99,"J:Beachplug"); p(100,"J:Search-Crown"); p(101,"J:Needle-Kiss"); p(102,"J:Bloatfloat");
        p(103,"J:Bagnadrana"); p(104,"J:Cokatolis"); p(105,"J:Bomb"); p(106,"J:Death-Claw");
        p(107,"J:2-Faced"); p(108,"J:Bandit"); p(109,"J:Bullmotor"); p(110,"J:Land-Worm");
        p(111,"B:Dyne"); p(112,"J:Bullmotor"); p(113,"J:Spencer"); p(114,"J:Joker");
        p(115,"J:Flapbeat"); p(116,"J:Harpy"); p(117,"J:Grand-Horn"); p(118,"J:Gagighandi");
        p(119,"J:Touch-Me"); p(120,"J:Crown-Lance"); p(121,"J:Flower-Prong"); p(122,"J:Flower-Prong");
        p(123,"J:Flower-Prong"); p(124,"J:Slaps"); p(125,"J:Kimara-Bug"); p(126,"J:Heavy-Tank");
        p(127,"B:Reno"); p(128,"B:Rude"); p(129,"J:Skeeskee"); p(130,"J:Griffin");
        p(131,"J:Golem"); p(132,"J:Bagrisk"); p(133,"J:Desert-Sahagin"); p(134,"J:Gi-Spector");
        p(135,"J:Sneaky-Step"); p(136,"J:Heg"); p(137,"J:Stinger"); p(138,"B:Soul Fire");
        p(139,"B:Gi Nattak"); p(140,"J:Nibel-Wolf"); p(141,"J:Velcher-Task"); p(142,"J:Bahba-Velamyu");
        p(143,"J:Valron"); p(144,"J:Battery-Cap"); p(145,"J:Mirage"); p(146,"J:Dorky-Face");
        p(147,"J:Jersey"); p(148,"J:Black-Bat"); p(149,"J:Ghirofelgo"); p(150,"J:Ghirofelgo");
        p(151,"J:Ying"); p(152,"J:Yang"); p(153,"J:Ying"); p(154,"B:Lost Number");
        p(155,"B:Lost Number"); p(156,"B:Lost Number"); p(157,"J:Dragon"); p(158,"J:Sonic-Speed");
        p(159,"J:Twin-Brain"); p(160,"J:Zuu"); p(161,"J:Kyuvilduns"); p(162,"J:Screamer");
        p(163,"B:Materia Keeper"); p(164,"B:Palmer"); p(165,"B:Palmer"); p(166,"B:Palmer");
        p(167,"J:Thunderbird"); p(168,"J:Razor-Weed"); p(169,"J:Edgehead"); p(170,"J:Bizarre-Bug");
        p(171,"J:Tail-Vault"); p(172,"J:Adamantaimai"); p(173,"J:Attack-Squad"); p(174,"J:Foulander");
        p(175,"J:Garuda"); p(176,"J:Jayjujayme"); p(177,"B:Rapps"); p(178,"B:Gorkii");
        p(179,"B:Shake"); p(180,"B:Chekhov"); p(181,"B:Staniv"); p(182,"B:Godo");
        p(183,"J:Toxic-Frog"); p(184,"J:Toxic-Frog"); p(185,"J:Under-Lizard"); p(186,"J:Kelzmelzer");
        p(187,"J:Dual-Horn"); p(188,"J:Tonadu"); p(189,"J:Toxic-Frog"); p(190,"J:Jemnezmy");
        p(191,"J:Doorbull"); p(192,"J:Ancient-Dragon"); p(193,"B:Red Dragon"); p(194,"J:8-Eye");
        p(195,"B:Demons Gate"); p(196,"B:Jenova∙LIFE"); p(197,"J:Vlakorados"); p(198,"J:Trickplay");
        p(199,"J:Trickplay"); p(200,"J:Boundfat"); p(201,"J:Malldancer"); p(202,"J:Grimguard");
        p(203,"J:Hungry"); p(204,"J:Acrophies"); p(205,"J:Ice-Golem"); p(206,"J:Shred");
        p(207,"J:Lessaloploth"); p(208,"J:Frozen-Nail"); p(209,"J:Jumping"); p(210,"J:Snow");
        p(211,"J:Bandersnatch"); p(212,"J:Magnade"); p(213,"F:Magnade"); p(214,"F:Magnade");
        p(215,"J:Malboro"); p(216,"J:Blue-Dragon"); p(217,"J:Icicle"); p(218,"J:Headbomber");
        p(219,"J:Stilva"); p(220,"J:Zolokalter"); p(221,"J:Evilhead"); p(222,"J:Cuahl");
        p(223,"J:Gigas"); p(224,"J:Grenade"); p(225,"J:Gremlin"); p(226,"J:Ironite");
        p(227,"J:Sculpture"); p(228,"B:Schizo"); p(229,"B:Schizo"); p(230,"J:Wind-Wing");
        p(231,"J:Dragon-Rider"); p(232,"J:Killbin"); p(233,"J:Tonberry"); p(234,"B:Jenova∙DEATH");
        p(235,"J:Roulette-Cannon"); p(236,"F:Roulette Cannon"); p(237,"J:SOLDIER-2nd"); p(238,"J:Death-Machine");
        p(239,"J:Slalom"); p(240,"J:Scissors"); p(241,"J:Scissors"); p(242,"J:Scissors");
        p(243,"J:Guard-System"); p(244,"J:Quick-Machine-Gun"); p(245,"J:Rocket-Launcher"); p(246,"J:Ghost-Ship");
        p(247,"J:Corvette"); p(248,"J:Diver-Nest"); p(249,"J:Submarine-Crew"); p(250,"J:Captain");
        p(251,"J:MP"); p(252,"J:Senior-Grunt"); p(253,"J:Hard-Attacker"); p(254,"J:Guardian");
        p(255,"J:Guardian"); p(256,"J:Guardian"); p(257,"J:Gun-Carrier"); p(258,"B:Carry Armor");
        p(259,"B:Carry Armor"); p(260,"B:Carry Armor"); p(261,"J:Rilfsak"); p(262,"J:Diablo");
        p(263,"J:Epiolnis"); p(264,"J:Ho-chu"); p(265,"J:Gas-Ducter"); p(266,"J:Wolfmeister");
        p(267,"J:Eagle-Gun"); p(268,"J:Serpent"); p(269,"J:Poodler"); p(270,"J:Bad-Rap");
        p(271,"J:Unknown"); p(272,"J:Unknown-3"); p(273,"J:Unknown-2"); p(274,"B:Reno");
        p(275,"B:Rude"); p(276,"J:Hippogriff"); p(277,"J:Head-Hunter"); p(278,"J:Spiral");
        p(279,"J:Crysales"); p(280,"J:Sea-Worm"); p(281,"B:Rude"); p(282,"B:CMD. Grand Horn");
        p(283,"B:CMD. Grand Horn"); p(284,"B:CMD. Grand Horn"); p(285,"J:Behemoth"); p(286,"J:Cromwell");
        p(287,"J:Manhole"); p(288,"J:Manhole"); p(289,"J:Crazy-Saw"); p(290,"J:Shadow-Maker");
        p(291,"J:Grosspanzer-Big"); p(292,"J:Grosspanzer-Small"); p(293,"J:Grosspanzer-Mobile"); p(294,"J:Gargoyle");
        p(295,"J:Gargoyle"); p(296,"B:Elena"); p(297,"B:Reno"); p(298,"B:Rude");
        p(299,"B:Proud Clod"); p(300,"B:Proud Clod"); p(301,"J:SOLDIER-1st"); p(302,"J:XCannon");
        p(303,"F:Waterpolo"); p(304,"J:Maximum-Kimaira"); p(305,"B:Professor Hojo"); p(306,"B:Helletic Hojo");
        p(307,"B:Helletic Hojo"); p(308,"B:Helletic Hojo"); p(309,"B:Lifeform-Hojo N"); p(310,"J:Magic-Pot");
        p(311,"J:Christopher"); p(312,"J:Gighee"); p(313,"J:King-Behemoth"); p(314,"J:Allemagne");
        p(315,"J:Dragon-Zombie"); p(316,"J:Armored-Golem"); p(317,"J:Master-Tonberry"); p(318,"J:Pollensalta");
        p(319,"J:Mover"); p(320,"J:Iron-Man"); p(321,"J:Parasite"); p(322,"J:Dark-Dragon");
        p(323,"J:Death-Dealer"); p(324,"B:Jenova∙SYNTHESIS"); p(325,"B:Bizarro∙Sephiroth"); p(326,"B:Bizarro∙Sephiroth");
        p(327,"B:Bizarro∙Sephiroth"); p(328,"B:Bizarro∙Sephiroth"); p(329,"B:Bizarro∙Sephiroth"); p(330,"B:Bizarro∙Sephiroth");
        p(331,"B:Safer∙Sephiroth"); p(332,"B:Sephiroth"); p(333,"B:Ultimate Weapon"); p(334,"B:Ultimate Weapon");
        p(335,"B:Ultimate Weapon"); p(336,"B:Ultimate Weapon"); p(337,"J:Cactuer"); p(338,"J:Goblin");
        p(339,"J:Chocobo"); p(340,"J:Chocobo"); p(341,"J:Chocobo"); p(342,"J:Chocobo");
        p(343,"J:Chocobo"); p(344,"J:Chocobo"); p(345,"J:Chocobo"); p(346,"J:Chocobo");
        p(347,"J:Chocobo"); p(348,"J:Chocobo"); p(349,"J:Chocobo"); p(350,"J:Chocobo");
        p(351,"J:Chocobo"); p(352,"J:Chocobo"); p(353,"J:Mystery-Ninja"); p(354,"J:Mystery-Ninja");
        p(355,"J:Mystery-Ninja"); p(356,"J:Mystery-Ninja"); p(357,"J:Mystery-Ninja"); p(358,"J:Mystery-Ninja");
        p(362,"J:Bad-Rap"); p(363,"J:Poodler"); p(364,"J:Cactuar"); p(365,"J:Underwater-MP");
        p(366,"J:Underwater-MP"); p(367,"J:Underwater-MP"); p(368,"J:Underwater-MP"); p(369,"J:Underwater-MP");
        // Extra Jegged slugs for direct name matching
        JEGGED_BY_NORM.put("1stray", "1st-Ray");
        JEGGED_BY_NORM.put("2faced", "2-Faced");
        JEGGED_BY_NORM.put("8eye", "8-Eye");
        JEGGED_BY_NORM.put("acrophies", "Acrophies");
        JEGGED_BY_NORM.put("adamantaimai", "Adamantaimai");
        JEGGED_BY_NORM.put("aerocombatant", "Aero-Combatant");
        JEGGED_BY_NORM.put("allemagne", "Allemagne");
        JEGGED_BY_NORM.put("ancientdragon", "Ancient-Dragon");
        JEGGED_BY_NORM.put("arkdragon", "Ark-Dragon");
        JEGGED_BY_NORM.put("armoredgolem", "Armored-Golem");
        JEGGED_BY_NORM.put("attacksquad", "Attack-Squad");
        JEGGED_BY_NORM.put("badrap", "Bad-Rap");
        JEGGED_BY_NORM.put("bagnadrana", "Bagnadrana");
        JEGGED_BY_NORM.put("bagrisk", "Bagrisk");
        JEGGED_BY_NORM.put("bahbavelamyu", "Bahba-Velamyu");
        JEGGED_BY_NORM.put("bandersnatch", "Bandersnatch");
        JEGGED_BY_NORM.put("bandit", "Bandit");
        JEGGED_BY_NORM.put("batterycap", "Battery-Cap");
        JEGGED_BY_NORM.put("beachplug", "Beachplug");
        JEGGED_BY_NORM.put("behemoth", "Behemoth");
        JEGGED_BY_NORM.put("bizarrebug", "Bizarre-Bug");
        JEGGED_BY_NORM.put("blackbat", "Black-Bat");
        JEGGED_BY_NORM.put("bloatfloat", "Bloatfloat");
        JEGGED_BY_NORM.put("bloodtaste", "Blood-Taste");
        JEGGED_BY_NORM.put("bluedragon", "Blue-Dragon");
        JEGGED_BY_NORM.put("blugu", "Blugu");
        JEGGED_BY_NORM.put("bomb", "Bomb");
        JEGGED_BY_NORM.put("boundfat", "Boundfat");
        JEGGED_BY_NORM.put("brainpod", "Brain-Pod");
        JEGGED_BY_NORM.put("bullmotor", "Bullmotor");
        JEGGED_BY_NORM.put("cactuar", "Cactuar");
        JEGGED_BY_NORM.put("cactuer", "Cactuer");
        JEGGED_BY_NORM.put("capparwire", "Capparwire");
        JEGGED_BY_NORM.put("captain", "Captain");
        JEGGED_BY_NORM.put("castanets", "Castanets");
        JEGGED_BY_NORM.put("ceasar", "Ceasar");
        JEGGED_BY_NORM.put("chocobo", "Chocobo");
        JEGGED_BY_NORM.put("christopher", "Christopher");
        JEGGED_BY_NORM.put("chusetank", "Chuse-Tank");
        JEGGED_BY_NORM.put("cokatolis", "Cokatolis");
        JEGGED_BY_NORM.put("corneoslackey", "Corneos-Lackey");
        JEGGED_BY_NORM.put("corvette", "Corvette");
        JEGGED_BY_NORM.put("crawler", "Crawler");
        JEGGED_BY_NORM.put("crazysaw", "Crazy-Saw");
        JEGGED_BY_NORM.put("cripshay", "Cripshay");
        JEGGED_BY_NORM.put("cromwell", "Cromwell");
        JEGGED_BY_NORM.put("crownlance", "Crown-Lance");
        JEGGED_BY_NORM.put("crysales", "Crysales");
        JEGGED_BY_NORM.put("cuahl", "Cuahl");
        JEGGED_BY_NORM.put("customsweeper", "Custom-Sweeper");
        JEGGED_BY_NORM.put("darkdragon", "Dark-Dragon");
        JEGGED_BY_NORM.put("deathclaw", "Death-Claw");
        JEGGED_BY_NORM.put("deathdealer", "Death-Dealer");
        JEGGED_BY_NORM.put("deathmachine", "Death-Machine");
        JEGGED_BY_NORM.put("deenglow", "Deenglow");
        JEGGED_BY_NORM.put("desertsahagin", "Desert-Sahagin");
        JEGGED_BY_NORM.put("devilride", "Devil-Ride");
        JEGGED_BY_NORM.put("diablo", "Diablo");
        JEGGED_BY_NORM.put("divernest", "Diver-Nest");
        JEGGED_BY_NORM.put("doorbull", "Doorbull");
        JEGGED_BY_NORM.put("dorkyface", "Dorky-Face");
        JEGGED_BY_NORM.put("dragon", "Dragon");
        JEGGED_BY_NORM.put("dragonrider", "Dragon-Rider");
        JEGGED_BY_NORM.put("dragonzombie", "Dragon-Zombie");
        JEGGED_BY_NORM.put("dualhorn", "Dual-Horn");
        JEGGED_BY_NORM.put("eaglegun", "Eagle-Gun");
        JEGGED_BY_NORM.put("edgehead", "Edgehead");
        JEGGED_BY_NORM.put("elfadunk", "Elfadunk");
        JEGGED_BY_NORM.put("eligor", "Eligor");
        JEGGED_BY_NORM.put("epiolnis", "Epiolnis");
        JEGGED_BY_NORM.put("evilhead", "Evilhead");
        JEGGED_BY_NORM.put("flapbeat", "Flapbeat");
        JEGGED_BY_NORM.put("flowerprong", "Flower-Prong");
        JEGGED_BY_NORM.put("formula", "Formula");
        JEGGED_BY_NORM.put("foulander", "Foulander");
        JEGGED_BY_NORM.put("frozennail", "Frozen-Nail");
        JEGGED_BY_NORM.put("gagighandi", "Gagighandi");
        JEGGED_BY_NORM.put("gargoyle", "Gargoyle");
        JEGGED_BY_NORM.put("garuda", "Garuda");
        JEGGED_BY_NORM.put("gasducter", "Gas-Ducter");
        JEGGED_BY_NORM.put("ghirofelgo", "Ghirofelgo");
        JEGGED_BY_NORM.put("ghost", "Ghost");
        JEGGED_BY_NORM.put("ghostship", "Ghost-Ship");
        JEGGED_BY_NORM.put("gispector", "Gi-Spector");
        JEGGED_BY_NORM.put("gigas", "Gigas");
        JEGGED_BY_NORM.put("gighee", "Gighee");
        JEGGED_BY_NORM.put("goblin", "Goblin");
        JEGGED_BY_NORM.put("golem", "Golem");
        JEGGED_BY_NORM.put("grandhorn", "Grand-Horn");
        JEGGED_BY_NORM.put("grangalan", "Grangalan");
        JEGGED_BY_NORM.put("grashtrike", "Grashtrike");
        JEGGED_BY_NORM.put("gremlin", "Gremlin");
        JEGGED_BY_NORM.put("grenade", "Grenade");
        JEGGED_BY_NORM.put("grenadecombatant", "Grenade-Combatant");
        JEGGED_BY_NORM.put("griffin", "Griffin");
        JEGGED_BY_NORM.put("grimguard", "Grimguard");
        JEGGED_BY_NORM.put("grosspanzerbig", "Grosspanzer-Big");
        JEGGED_BY_NORM.put("grosspanzermobile", "Grosspanzer-Mobile");
        JEGGED_BY_NORM.put("grosspanzersmall", "Grosspanzer-Small");
        JEGGED_BY_NORM.put("grunt", "Grunt");
        JEGGED_BY_NORM.put("guardhound", "Guard-Hound");
        JEGGED_BY_NORM.put("guardsystem", "Guard-System");
        JEGGED_BY_NORM.put("guardian", "Guardian");
        JEGGED_BY_NORM.put("guncarrier", "Gun-Carrier");
        JEGGED_BY_NORM.put("hammerblaster", "Hammer-Blaster");
        JEGGED_BY_NORM.put("hardattacker", "Hard-Attacker");
        JEGGED_BY_NORM.put("harpy", "Harpy");
        JEGGED_BY_NORM.put("headhunter", "Head-Hunter");
        JEGGED_BY_NORM.put("headbomber", "Headbomber");
        JEGGED_BY_NORM.put("heavytank", "Heavy-Tank");
        JEGGED_BY_NORM.put("hedgehogpie", "Hedgehog-Pie");
        JEGGED_BY_NORM.put("heg", "Heg");
        JEGGED_BY_NORM.put("hellhouse", "Hell-House");
        JEGGED_BY_NORM.put("hellridervr2", "Hell-Rider-VR2");
        JEGGED_BY_NORM.put("hippogriff", "Hippogriff");
        JEGGED_BY_NORM.put("hochu", "Ho-chu");
        JEGGED_BY_NORM.put("hungry", "Hungry");
        JEGGED_BY_NORM.put("icegolem", "Ice-Golem");
        JEGGED_BY_NORM.put("icicle", "Icicle");
        JEGGED_BY_NORM.put("ironman", "Iron-Man");
        JEGGED_BY_NORM.put("ironite", "Ironite");
        JEGGED_BY_NORM.put("jayjujayme", "Jayjujayme");
        JEGGED_BY_NORM.put("jemnezmy", "Jemnezmy");
        JEGGED_BY_NORM.put("jersey", "Jersey");
        JEGGED_BY_NORM.put("joker", "Joker");
        JEGGED_BY_NORM.put("jumping", "Jumping");
        JEGGED_BY_NORM.put("kalmfang", "Kalm-Fang");
        JEGGED_BY_NORM.put("kelzmelzer", "Kelzmelzer");
        JEGGED_BY_NORM.put("killbin", "Killbin");
        JEGGED_BY_NORM.put("kimarabug", "Kimara-Bug");
        JEGGED_BY_NORM.put("kingbehemoth", "King-Behemoth");
        JEGGED_BY_NORM.put("kyuvilduns", "Kyuvilduns");
        JEGGED_BY_NORM.put("landworm", "Land-Worm");
        JEGGED_BY_NORM.put("lessaloploth", "Lessaloploth");
        JEGGED_BY_NORM.put("levrikon", "Levrikon");
        JEGGED_BY_NORM.put("mp", "MP");
        JEGGED_BY_NORM.put("madouge", "Madouge");
        JEGGED_BY_NORM.put("magicpot", "Magic-Pot");
        JEGGED_BY_NORM.put("magnade", "Magnade");
        JEGGED_BY_NORM.put("malboro", "Malboro");
        JEGGED_BY_NORM.put("malldancer", "Malldancer");
        JEGGED_BY_NORM.put("mandragora", "Mandragora");
        JEGGED_BY_NORM.put("manhole", "Manhole");
        JEGGED_BY_NORM.put("marine", "Marine");
        JEGGED_BY_NORM.put("mastertonberry", "Master-Tonberry");
        JEGGED_BY_NORM.put("maximumkimaira", "Maximum-Kimaira");
        JEGGED_BY_NORM.put("midgarzolom", "Midgar-Zolom");
        JEGGED_BY_NORM.put("mightygrunt", "Mighty-Grunt");
        JEGGED_BY_NORM.put("mirage", "Mirage");
        JEGGED_BY_NORM.put("monodrive", "Mono-Drive");
        JEGGED_BY_NORM.put("mothslasher", "Moth-Slasher");
        JEGGED_BY_NORM.put("mover", "Mover");
        JEGGED_BY_NORM.put("mu", "Mu");
        JEGGED_BY_NORM.put("mysteryninja", "Mystery-Ninja");
        JEGGED_BY_NORM.put("needlekiss", "Needle-Kiss");
        JEGGED_BY_NORM.put("nerosuferoth", "Nerosuferoth");
        JEGGED_BY_NORM.put("nibelwolf", "Nibel-Wolf");
        JEGGED_BY_NORM.put("parasite", "Parasite");
        JEGGED_BY_NORM.put("pollensalta", "Pollensalta");
        JEGGED_BY_NORM.put("poodler", "Poodler");
        JEGGED_BY_NORM.put("protomachinegun", "Proto-Machinegun");
        JEGGED_BY_NORM.put("prowler", "Prowler");
        JEGGED_BY_NORM.put("quickmachinegun", "Quick-Machine-Gun");
        JEGGED_BY_NORM.put("razorweed", "Razor-Weed");
        JEGGED_BY_NORM.put("rilfsak", "Rilfsak");
        JEGGED_BY_NORM.put("rocketlauncher", "Rocket-Launcher");
        JEGGED_BY_NORM.put("roulettecannon", "Roulette-Cannon");
        JEGGED_BY_NORM.put("soldier1st", "SOLDIER-1st");
        JEGGED_BY_NORM.put("soldier2nd", "SOLDIER-2nd");
        JEGGED_BY_NORM.put("soldier3rd", "SOLDIER-3rd");
        JEGGED_BY_NORM.put("sahagin", "Sahagin");
        JEGGED_BY_NORM.put("scissors", "Scissors");
        JEGGED_BY_NORM.put("scotch", "Scotch");
        JEGGED_BY_NORM.put("screamer", "Screamer");
        JEGGED_BY_NORM.put("scrutineye", "Scrutin-Eye");
        JEGGED_BY_NORM.put("sculpture", "Sculpture");
        JEGGED_BY_NORM.put("seaworm", "Sea-Worm");
        JEGGED_BY_NORM.put("searchcrown", "Search-Crown");
        JEGGED_BY_NORM.put("seniorgrunt", "Senior-Grunt");
        JEGGED_BY_NORM.put("serpent", "Serpent");
        JEGGED_BY_NORM.put("shadowmaker", "Shadow-Maker");
        JEGGED_BY_NORM.put("shred", "Shred");
        JEGGED_BY_NORM.put("skeeskee", "Skeeskee");
        JEGGED_BY_NORM.put("slalom", "Slalom");
        JEGGED_BY_NORM.put("slaps", "Slaps");
        JEGGED_BY_NORM.put("smogger", "Smogger");
        JEGGED_BY_NORM.put("sneakystep", "Sneaky-Step");
        JEGGED_BY_NORM.put("snow", "Snow");
        JEGGED_BY_NORM.put("sonicspeed", "Sonic-Speed");
        JEGGED_BY_NORM.put("specialcombatant", "Special-Combatant");
        JEGGED_BY_NORM.put("spencer", "Spencer");
        JEGGED_BY_NORM.put("spiral", "Spiral");
        JEGGED_BY_NORM.put("stilva", "Stilva");
        JEGGED_BY_NORM.put("stinger", "Stinger");
        JEGGED_BY_NORM.put("submarinecrew", "Submarine-Crew");
        JEGGED_BY_NORM.put("sweeper", "Sweeper");
        JEGGED_BY_NORM.put("sworddance", "Sword-Dance");
        JEGGED_BY_NORM.put("tailvault", "Tail-Vault");
        JEGGED_BY_NORM.put("thunderbird", "Thunderbird");
        JEGGED_BY_NORM.put("tonadu", "Tonadu");
        JEGGED_BY_NORM.put("tonberry", "Tonberry");
        JEGGED_BY_NORM.put("touchme", "Touch-Me");
        JEGGED_BY_NORM.put("toxicfrog", "Toxic-Frog");
        JEGGED_BY_NORM.put("trickplay", "Trickplay");
        JEGGED_BY_NORM.put("twinbrain", "Twin-Brain");
        JEGGED_BY_NORM.put("underlizard", "Under-Lizard");
        JEGGED_BY_NORM.put("underwatermp", "Underwater-MP");
        JEGGED_BY_NORM.put("unknown", "Unknown");
        JEGGED_BY_NORM.put("unknown2", "Unknown-2");
        JEGGED_BY_NORM.put("unknown3", "Unknown-3");
        JEGGED_BY_NORM.put("valron", "Valron");
        JEGGED_BY_NORM.put("vargidpolice", "Vargid-Police");
        JEGGED_BY_NORM.put("velchertask", "Velcher-Task");
        JEGGED_BY_NORM.put("vice", "Vice");
        JEGGED_BY_NORM.put("vlakorados", "Vlakorados");
        JEGGED_BY_NORM.put("warningboard", "Warning-Board");
        JEGGED_BY_NORM.put("wholeeater", "Whole-Eater");
        JEGGED_BY_NORM.put("windwing", "Wind-Wing");
        JEGGED_BY_NORM.put("wolfmeister", "Wolfmeister");
        JEGGED_BY_NORM.put("xcannon", "XCannon");
        JEGGED_BY_NORM.put("yang", "Yang");
        JEGGED_BY_NORM.put("ying", "Ying");
        JEGGED_BY_NORM.put("zemzelett", "Zemzelett");
        JEGGED_BY_NORM.put("zenene", "Zenene");
        JEGGED_BY_NORM.put("zolokalter", "Zolokalter");
        JEGGED_BY_NORM.put("zuu", "Zuu");
    }

    static boolean isBoss(int eid, String name, int maxHp) {
        String spec = BY_EID.get(eid);
        if (spec != null && spec.startsWith("B:")) return true;
        if (maxHp >= 10000) return true;
        if (name != null) {
            String n = name.toLowerCase(Locale.ROOT);
            if (n.contains("jenova") || n.contains("jénova") || n.contains("sephiroth") || n.contains("sefirot")
                    || n.contains("weapon") || n.contains("arma ") || n.contains("escorpión")
                    || n.contains("scorpion") || n.contains("turk") || n.contains("reno") || n.contains("rude")
                    || n.contains("elena") || n.contains("rufus") || n.contains("hojo") || n.contains("palmer")) {
                return true;
            }
        }
        return false;
    }

    private static String normKey(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    private static String cacheKey(int eid, String name) {
        if (eid > 0 && BY_EID.containsKey(eid)) return "eid_" + eid;
        String nk = normKey(name);
        return nk.isEmpty() ? ("eid_" + eid) : ("n_" + nk);
    }

    /** Returns cached bitmap immediately, or null while loading asynchronously on a background thread. */
    static Bitmap get(Context ctx, int eid, String name, Runnable onLoaded) {
        String key = cacheKey(eid, name);
        Bitmap bm = MEM.get(key);
        if (bm != null) return bm;
        Long failedAt = FAILED.get(key);
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_MS) return null;
        if (!IN_FLIGHT.add(key)) return null;

        final Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            try {
                File dir = new File(app.getCacheDir(), "enemy_art");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, key + ".img");
                Bitmap loaded = null;
                if (f.isFile() && f.length() > 64) {
                    loaded = BitmapFactory.decodeFile(f.getAbsolutePath());
                }
                if (loaded == null) {
                    byte[] raw = fetchRemote(eid, name);
                    if (raw != null && raw.length > 64) {
                        Bitmap decoded = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                        if (decoded != null) {
                            loaded = decoded;
                            try (FileOutputStream out = new FileOutputStream(f)) {
                                out.write(raw);
                            } catch (Exception ignored) { }
                        }
                    }
                }
                if (loaded != null) {
                    MEM.put(key, loaded);
                    FAILED.remove(key);
                    if (onLoaded != null) onLoaded.run();
                } else {
                    FAILED.put(key, System.currentTimeMillis());
                }
            } catch (Exception ignored) {
                FAILED.put(key, System.currentTimeMillis());
            } finally {
                IN_FLIGHT.remove(key);
            }
        });
        return null;
    }

    private static byte[] fetchRemote(int eid, String name) {
        String spec = BY_EID.get(eid);
        if (spec != null) {
            if (spec.startsWith("J:")) {
                String slug = spec.substring(2);
                byte[] b = download(JEGGED_BASE + slug + "-200w.webp");
                if (b != null) return b;
                b = download(JEGGED_BASE + slug + ".webp");
                if (b != null) return b;
                return fetchFandom(slug.replace('-', ' '));
            } else {
                String title = spec.substring(2);
                byte[] b = fetchFandom(title);
                if (b != null) return b;
            }
        }
        // Fallback by enemy name (e.g. custom mod enemy or English name)
        String slug = JEGGED_BY_NORM.get(normKey(name));
        if (slug != null) {
            byte[] b = download(JEGGED_BASE + slug + "-200w.webp");
            if (b != null) return b;
        }
        if (name != null && !name.trim().isEmpty()) {
            return fetchFandom(name.trim());
        }
        return null;
    }

    private static byte[] fetchFandom(String title) {
        try {
            String titles = title + " (Final Fantasy VII)|" + title;
            String q = FANDOM_API
                    + "?action=query&prop=pageimages&pithumbsize=240&redirects=1&format=json&titles="
                    + URLEncoder.encode(titles, "UTF-8");
            byte[] jbytes = download(q);
            if (jbytes == null) return null;
            JSONObject root = new JSONObject(new String(jbytes, StandardCharsets.UTF_8));
            JSONObject query = root.optJSONObject("query");
            if (query == null) return null;
            JSONObject pages = query.optJSONObject("pages");
            if (pages == null) return null;
            String bestUrl = null;
            String fallbackUrl = null;
            for (Iterator<String> it = pages.keys(); it.hasNext(); ) {
                JSONObject page = pages.optJSONObject(it.next());
                if (page == null) continue;
                JSONObject thumb = page.optJSONObject("thumbnail");
                if (thumb == null) continue;
                String src = thumb.optString("source");
                if (src.isEmpty()) continue;
                String pt = page.optString("title", "");
                if (pt.contains("Final Fantasy VII")) {
                    bestUrl = src;
                    break;
                }
                if (fallbackUrl == null) fallbackUrl = src;
            }
            String pick = bestUrl != null ? bestUrl : fallbackUrl;
            return pick != null ? download(pick) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static byte[] download(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "image/webp,image/png,image/*,*/*;q=0.8");
            if (urlStr.contains("wikia.nocookie.net") || urlStr.contains("fandom.com")) {
                conn.setRequestProperty("Referer", "https://finalfantasy.fandom.com/");
            }
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 2 * 1024 * 1024) return null;   // safety cap 2 MB
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Draw either the cached render (aspect-fit inside box) or a crisp offline archetype emblem. */
    static void drawPortrait(Canvas c, RectF box, Bitmap bm, int eid, String name, boolean boss,
                             Paint fill, Paint stroke, Paint textPaint, Paint bmpPaint, float u) {
        float rad = 10 * u;
        fill.setShader(new LinearGradient(box.left, box.top, box.left, box.bottom,
                boss ? 0xFF3E2610 : 0xFF142248, boss ? 0xFF1A0E06 : 0xFF0A1026, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, rad, rad, fill);
        fill.setShader(null);

        if (bm != null && !bm.isRecycled()) {
            float pad = 4 * u;
            float aw = box.width() - 2 * pad, ah = box.height() - 2 * pad;
            float bw = Math.max(1, bm.getWidth()), bh = Math.max(1, bm.getHeight());
            float sc = Math.min(aw / bw, ah / bh);
            float dw = bw * sc, dh = bh * sc;
            float dl = box.centerX() - dw / 2f, dt = box.centerY() - dh / 2f;
            Rect src = new Rect(0, 0, bm.getWidth(), bm.getHeight());
            RectF dst = new RectF(dl, dt, dl + dw, dt + dh);
            c.save();
            Path clip = new Path();
            clip.addRoundRect(box, rad, rad, Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(bm, src, dst, bmpPaint);
            c.restore();
        } else {
            drawOfflineEmblem(c, box, name, boss, fill, stroke, textPaint, u);
        }

        stroke.setColor(boss ? 0xFFF5C84A : 0x7090B8F0);
        stroke.setStrokeWidth((boss ? 2.5f : 1.8f) * u);
        c.drawRoundRect(box, rad, rad, stroke);
    }

    private static void drawOfflineEmblem(Canvas c, RectF box, String name, boolean boss,
                                          Paint fill, Paint stroke, Paint textPaint, float u) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        int accent;
        String sym;
        if (boss) {
            accent = 0xFFF5C84A; sym = "★";
        } else if (n.contains("robot") || n.contains("sweep") || n.contains("barrer") || n.contains("cannon")
                || n.contains("cañón") || n.contains("gun") || n.contains("ray") || n.contains("tank")
                || n.contains("mech") || n.contains("máq") || n.contains("drive") || n.contains("sensor")) {
            accent = 0xFF78C8FF; sym = "⚙";
        } else if (n.contains("sold") || n.contains("mp") || n.contains("grunt") || n.contains("guard")
                || n.contains("shinra") || n.contains("cap") || n.contains("combat")) {
            accent = 0xFFA0B8E8; sym = "⚔";
        } else if (n.contains("drag") || n.contains("behem") || n.contains("bégimo") || n.contains("hound")
                || n.contains("perro") || n.contains("wolf") || n.contains("lobo") || n.contains("zolom")) {
            accent = 0xFFFF8868; sym = "❖";
        } else if (n.contains("ghost") || n.contains("fantasma") || n.contains("soul") || n.contains("alma")
                || n.contains("zombie") || n.contains("skull") || n.contains("muert")) {
            accent = 0xFFC898FF; sym = "☠";
        } else {
            accent = 0xFF88E0B0;
            String t = name == null ? "?" : name.trim();
            sym = t.isEmpty() ? "?" : t.substring(0, 1).toUpperCase(Locale.ROOT);
        }
        float cx = box.centerX(), cy = box.centerY();
        float cr = Math.min(box.width(), box.height()) * 0.34f;
        fill.setColor((accent & 0x00FFFFFF) | 0x28000000);
        c.drawCircle(cx, cy, cr, fill);
        stroke.setColor((accent & 0x00FFFFFF) | 0x90000000);
        stroke.setStrokeWidth(1.6f * u);
        c.drawCircle(cx, cy, cr, stroke);

        Paint.Align oldAlign = textPaint.getTextAlign();
        float sz = Math.min(box.width(), box.height()) * 0.42f;
        textPaint.setTextSize(sz);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(accent);
        c.drawText(sym, cx, cy + sz * 0.35f, textPaint);
        textPaint.setTextAlign(oldAlign);
    }
}

