# Changelog

## [2.4.0](https://github.com/TUBS-IVS/eqasim-java-bs/compare/v2.3.1...v2.4.0) (2027-01-02)


### Features

* coordinate household car use across mode choice and QSim ([344cbc8](https://github.com/TUBS-IVS/eqasim-java-bs/commit/344cbc8f08328f2585be4a45002bc5357b3bfc28))
* Give large facilities a high-capacity access link (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([f91a690](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f91a6909fa0b87bb7187456eaa9e2c17e1b9524b))
* Give large sites a parking-lot based road access (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([5de5413](https://github.com/TUBS-IVS/eqasim-java-bs/commit/5de5413b6826d7ebc38a6639f3eb165f735e5c96))
* keep same-facility leisure trips on foot or by bicycle in the mode choice (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([7ad6ae7](https://github.com/TUBS-IVS/eqasim-java-bs/commit/7ad6ae72e23498511ba0a20fcee79ded7cacbcfd))
* keep trips into a stroll activity on walk or bicycle (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([9a373d2](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9a373d21bd9c0ab8519d9cec0f7eadce1de7274d))
* keep vehicle legs in border tours when the mode choice isolates outside trips ([ae6a10a](https://github.com/TUBS-IVS/eqasim-java-bs/commit/ae6a10a1c753537597145cc722ad0277ede58cfb))
* keep vehicle legs in border tours when the mode choice isolates outside trips (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([c91c1e2](https://github.com/TUBS-IVS/eqasim-java-bs/commit/c91c1e2be2ae10245aee4cf55773abe975c65579))
* let the standalone mode choice keep the plans of excluded subpopulations ([4db7d6d](https://github.com/TUBS-IVS/eqasim-java-bs/commit/4db7d6d3798eb306f41eeee13ffc65e95543946f))
* let the standalone mode choice keep the plans of excluded subpopulations ([f0b8917](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f0b8917e10d368739980d64551b0245a2b7921fe))
* parking cost zones v2 + v3 - garage options, feasibility, price-weighted options, EV exemption, report v4 ([#436](https://github.com/TUBS-IVS/eqasim-java-bs/issues/436)) ([4c1af4a](https://github.com/TUBS-IVS/eqasim-java-bs/commit/4c1af4a42f3fbe06977999c652a50ec08bc58e8c))
* price PT with the VRB zone tariff, a day-ticket cap and a long-distance routing cost ([da8b024](https://github.com/TUBS-IVS/eqasim-java-bs/commit/da8b02443f4b822bf356f365609d05f6e1ecdc41))
* Read parking lots and allocate persons to access groups (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([f19182f](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f19182f48d8ce12cfd5f914acd2c8554644856c1))
* review PRs in rounds, verify fixes, check the stated intent, cap automatic rounds ([1c4a042](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1c4a0424737478b7b7b24a03d7f4fb52cb2c0c47))
* Run the large-site access step with parking lots, two summaries and bounds (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([a3b6f47](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a3b6f475d84048f1ce8e171ea8679fbbaed953cc))
* separate passenger availability from driver car access ([7c1f870](https://github.com/TUBS-IVS/eqasim-java-bs/commit/7c1f8703385e83745a2cc116bb3504f435a557fd))
* Spread the car access of large work and university sites over their parking lots (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([bcdd8fe](https://github.com/TUBS-IVS/eqasim-java-bs/commit/bcdd8fe1cbd88f40aaf1f292f6f20f1c647ae8ec))
* take the values of the mode choice and the run from the pipeline ([99c9bd8](https://github.com/TUBS-IVS/eqasim-java-bs/commit/99c9bd87db35e4282028657128ea3027366fe369))
* write access and egress stop ids per leg in the batch public transport router ([9a21189](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9a21189c3e2cdd46174a2a7b8a8635247c6bdd9a))
* write access and egress stop ids per pt leg in the batch public transport router ([863c09a](https://github.com/TUBS-IVS/eqasim-java-bs/commit/863c09a34a67ad37fafa1c3caec36f4ee0baf7d4))
* write MATSim's distance statistics with the diary length of loop trips (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([48adfc0](https://github.com/TUBS-IVS/eqasim-java-bs/commit/48adfc04fca7163b73d685496551b7ebb8bae6f8))


### Bug Fixes

* add no vehicle leg on a same-facility leisure trip of a border tour (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([f8accd1](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f8accd10cc15e1368452e7986bfbb85bdbede9ed))
* add the crossing penalty to travel time factors and use the factor of the running time slot ([627c5e9](https://github.com/TUBS-IVS/eqasim-java-bs/commit/627c5e990e6cf2e3d82ae442020dbc5f2cb90a34))
* board the first vehicle of any line to the egress stop after a missed departure (eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([5446f59](https://github.com/TUBS-IVS/eqasim-java-bs/commit/5446f59fe76f8136db29d221d0b2cc1eaf16820d))
* **braunschweig:** coordinate shared cars by availability and vehicle tariffs ([e7d4916](https://github.com/TUBS-IVS/eqasim-java-bs/commit/e7d491607342c1b699bd54aa25035c551ceaad87))
* **braunschweig:** give car passengers the car travel times when modes are measured apart ([336d4da](https://github.com/TUBS-IVS/eqasim-java-bs/commit/336d4da440a4fbb701157b4f34b120c50672bcaa))
* **braunschweig:** let trucks see the delay of cars where no truck was measured ([4bd1fa9](https://github.com/TUBS-IVS/eqasim-java-bs/commit/4bd1fa9216448137865c206e9f4b5c2ab8001d42))
* **braunschweig:** start with a road mode that MATSim does not observe and drop a doubled speed limit ([d90b554](https://github.com/TUBS-IVS/eqasim-java-bs/commit/d90b554b2ec2a96f9295f693405b3c4ed7800d79))
* Cache DMC trip estimates per person so iteration-1 replanning stays linear ([c4051c1](https://github.com/TUBS-IVS/eqasim-java-bs/commit/c4051c1671b0cf95e57f8fdd127f11092a886973))
* Cache DMC trip estimates per person so iteration-1 replanning stays linear ([7874743](https://github.com/TUBS-IVS/eqasim-java-bs/commit/787474367187e23f25d5c4659abebb8da8c9f0b8))
* catch worker errors, isolate progress-thread tests, keep the primary failure (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([a12bf55](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a12bf55ec33c7a96a810e1e7794f76b94ad63c84))
* classify batch router walk legs by their position among the legs ([e1c76b0](https://github.com/TUBS-IVS/eqasim-java-bs/commit/e1c76b0e9e744681e01332bcd2b846fcfb170487))
* classify batch router walk legs by their position among the legs ([bf947ec](https://github.com/TUBS-IVS/eqasim-java-bs/commit/bf947ecd8f712a41d1822b47c1c4ff596e00db38))
* count and mark pt trips that the plan router replaces by a walk ([686048f](https://github.com/TUBS-IVS/eqasim-java-bs/commit/686048f96e5dae14d1c8f3bfa734d3efa05fb891))
* count and mark pt trips that the plan router replaces by a walk ([83ffec7](https://github.com/TUBS-IVS/eqasim-java-bs/commit/83ffec703d017e1a0dc64343b2b356e5c1835d91))
* count every model round against the review cap; no verify run for a merge of main ([32e34b2](https://github.com/TUBS-IVS/eqasim-java-bs/commit/32e34b263db9846f6a7aded64f8abe5c9700485a))
* count failed Claude review runs against the round cap ([17aa053](https://github.com/TUBS-IVS/eqasim-java-bs/commit/17aa053f21778caf2700ad7c7b285b06eef9848f))
* count failed Claude review runs; remove the temporary model step ([bfbe765](https://github.com/TUBS-IVS/eqasim-java-bs/commit/bfbe7654abe276c331654eda7f880ca7e703e47a))
* count person kilometres exactly as MATSim does and pin the parity in a test (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([f2af73b](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f2af73b231c6eb7edfa2eb0983fc23253a42affd))
* count the same-facility leisure trips the mode choice evaluates and exempt them from the border tour rule (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([496d362](https://github.com/TUBS-IVS/eqasim-java-bs/commit/496d362cc8ced2c18929520ab9c5d53c6e13d1f6))
* cut transit trips at the kept timetable and keep routes to the configured hubs (eqasim-bs[#574](https://github.com/TUBS-IVS/eqasim-java-bs/issues/574)) ([c534330](https://github.com/TUBS-IVS/eqasim-java-bs/commit/c5343300e02d51f0247fa494080c5a9b536409f4))
* derive the reference income of the cost term from the region ([3a99fd5](https://github.com/TUBS-IVS/eqasim-java-bs/commit/3a99fd5035c654670e78821ecbb16a3b11a3072d))
* end failed mode choice runs, and keep the trips the mode choice does not re-choose intact ([3f398bd](https://github.com/TUBS-IVS/eqasim-java-bs/commit/3f398bdfe0960096b1702def8fa772b7db6e8e23))
* end the standalone mode choice when a worker fails instead of hanging (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([9771601](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9771601cff223985510605e3ff33ad993c72ad58))
* fail facility placement when a worker fails instead of leaving facilities unlinked (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([72dedcf](https://github.com/TUBS-IVS/eqasim-java-bs/commit/72dedcfdef78b858df4588e1bb5d816d1be085ee))
* fail the standalone mode choice fast and close progress as a resource (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([3dbc283](https://github.com/TUBS-IVS/eqasim-java-bs/commit/3dbc2834a8f3dd681578b68a13bf94cb5dd5faac))
* Give Guice an ASM that reads the Java 25 class files of MATSim and this build ([9fef4bd](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9fef4bde5dfa976a1fa66235588385661c1377d9))
* Give Guice an ASM that reads the Java 25 class files of MATSim and this build ([f3f1e2d](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f3f1e2dd7f7d92028abed16680e8296411deb76b))
* give the review model new-file line numbers ([ca33bf3](https://github.com/TUBS-IVS/eqasim-java-bs/commit/ca33bf3d7a399d6175e14f5972b98cd63a190b1d))
* give the review model new-file line numbers ([512963b](https://github.com/TUBS-IVS/eqasim-java-bs/commit/512963babfa7cbb4a586a7be529afb058814768b))
* guard null access and egress stop ids in the batch public transport router ([a1f4494](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a1f44946afd387e2bf5257a1841019fdae094f98))
* Harden the large-site access step after the final review (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([1e2fcc4](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1e2fcc4b2e16f448020b77822f14e6dbdec874dd))
* import Function and order imports in PopulationRouter ([9cab440](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9cab44012e8da3ae5449d0fe7e36be703e7db021))
* Keep a cut car trip a car trip when its access walk crosses the border (eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([7b02f70](https://github.com/TUBS-IVS/eqasim-java-bs/commit/7b02f70a44d81de022b5fc77f8db1c0656d988c3))
* Keep a cut car trip a car trip when its access walk crosses the border (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([d3bb8cf](https://github.com/TUBS-IVS/eqasim-java-bs/commit/d3bb8cfa8fbf413315f0942be2a0887831b01c45))
* Keep a facility link that the facilities file already carries (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([4555f58](https://github.com/TUBS-IVS/eqasim-java-bs/commit/4555f58567d2be8c017397a04813e0f5168a4ce0))
* Keep a facility link that the facilities file already carries (TUBS-IVS/eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([6c26bec](https://github.com/TUBS-IVS/eqasim-java-bs/commit/6c26bec18b0cd4eaa96e7980ca1dc41a37811a96))
* keep filtered trips unchanged in the MATSim mode choice replanning too (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([87930d3](https://github.com/TUBS-IVS/eqasim-java-bs/commit/87930d304daa49bcf845b7d73da0574a7af7a5c5))
* keep the crossing penalty with travel time factors and report the share of unfinished legs ([a629d6b](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a629d6bb7ce1b0879da9f1aa29f617d0d2100161))
* keep the last inside stop and the timetable when cutting transit routes ([21c1045](https://github.com/TUBS-IVS/eqasim-java-bs/commit/21c1045c4d6ffd55d362927cd485fd09f7cb1d0b))
* keep the last inside stop when cutting a transit route that leaves the extent ([19fe3d2](https://github.com/TUBS-IVS/eqasim-java-bs/commit/19fe3d24f6225fc28fa20687bbdb54b36aa89a1b))
* keep the relaxed-leg log line consistent and qualify the initial-chain note (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([ab56318](https://github.com/TUBS-IVS/eqasim-java-bs/commit/ab56318a118ab17777ba57bc6b149b25c95ea8fb))
* keep the timetable of transit routes that the cutter shortens at their start ([83312f9](https://github.com/TUBS-IVS/eqasim-java-bs/commit/83312f93288bbc137780a4019980b8c620957985))
* keep trips the standalone mode choice does not re-choose unchanged, walk-fallback stamp included (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([f39b2b3](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f39b2b39decc1856dbd32ba6692d893fc5d1381c))
* Locale-independent walk fallback log, import order, tests for no-reroute and count summation ([a3873e9](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a3873e9adbf0ddb1f9bd55cbafb0aebedf9a93e4))
* log the final relaxed-leg rate, pin the length filter and the name binding (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([bfadaa6](https://github.com/TUBS-IVS/eqasim-java-bs/commit/bfadaa6bffb12eb7b5f549ca247d113a5c1c97b5))
* move a plan earlier when its routed last arrival is too late (eqasim-bs[#465](https://github.com/TUBS-IVS/eqasim-java-bs/issues/465)) ([8fa2184](https://github.com/TUBS-IVS/eqasim-java-bs/commit/8fa2184a0256ed5bfbbfd749c895d50e8b1f6ef4))
* name the summary listener after both leisure trip rules and pin the attribute round trip (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([3fbbc11](https://github.com/TUBS-IVS/eqasim-java-bs/commit/3fbbc11e8b8ce0c6477a2cd8c5e94ee7f2dfcd8c))
* plan car trips with the crossing penalty and compare each drive with its own leg ([64c4cb9](https://github.com/TUBS-IVS/eqasim-java-bs/commit/64c4cb9f63ac76b87666fd52e535b179cdd06304))
* re-route the kept trips in the loop with eqasim routing so the walk-fallback stamp survives (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([c4a1bbc](https://github.com/TUBS-IVS/eqasim-java-bs/commit/c4a1bbc502dc76edbfaf5228e5a547cd8692464e))
* read the out-and-back stroll attribute (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([8bdd059](https://github.com/TUBS-IVS/eqasim-java-bs/commit/8bdd0591bfb0158beeb68592d6250489c93995b8))
* reject non-integral money and count values in the VRB fare model ([d224ca2](https://github.com/TUBS-IVS/eqasim-java-bs/commit/d224ca2e2e678086d671483628a69333c6e58bbf))
* remove a stale VRB zone from stop facilities outside every polygon ([a9529a3](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a9529a34cfa063393b0138673cbaf39a011b0a5c))
* route kept trips deterministically and report their walk fallbacks (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([a7b05a8](https://github.com/TUBS-IVS/eqasim-java-bs/commit/a7b05a8a1b55ba2b5f899346d840d8fea87becb1))
* state the filter contract, test the finder wiring and name the kept trips in the log (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([eb27a47](https://github.com/TUBS-IVS/eqasim-java-bs/commit/eb27a4712efb3b57bd2fa19bd4a1270b93384cb9))
* Stop the build when the Guice jars of the pom differ in version ([1fefa1f](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1fefa1fa1e19044ddaf53c9062ec21711ae80ab1))
* take the freight rerouting share from the relative weights ([3fdba88](https://github.com/TUBS-IVS/eqasim-java-bs/commit/3fdba883f4239997a67ea6cee7b2432533ee388b))
* treat a malformed out-and-back stroll attribute as an error (eqasim-bs[#679](https://github.com/TUBS-IVS/eqasim-java-bs/issues/679)) ([e83ca96](https://github.com/TUBS-IVS/eqasim-java-bs/commit/e83ca961f080d52d916a036ebc9e7b6b2d5bfc0e))
* treat border-tour vehicle legs without vehicle availability as free legs and count them (eqasim-bs[#678](https://github.com/TUBS-IVS/eqasim-java-bs/issues/678)) ([f51bb13](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f51bb135832c346f32e5ff0cac17c2b0efb8eaa2))

## [2.3.1](https://github.com/TUBS-IVS/eqasim-java-bs/compare/v2.3.0...v2.3.1) (2026-08-20)


### Bug Fixes

* guarantee termination on the failure path as well ([c3297ee](https://github.com/TUBS-IVS/eqasim-java-bs/commit/c3297eedd32818165f01bac7e290028225f3816c))
* terminate the braunschweig run explicitly so a leaked SimWrapper reader thread cannot hang the JVM ([03c1d68](https://github.com/TUBS-IVS/eqasim-java-bs/commit/03c1d680efe60dc20a9cf7ab9478f3833038e12f))

## [2.3.0](https://github.com/TUBS-IVS/eqasim-java-bs/compare/v2.2.0...v2.3.0) (2026-08-17)


### Features

* **core:** add escort activity type to GenerateConfig ACTIVITY_TYPES (eqasim-bs [#201](https://github.com/TUBS-IVS/eqasim-java-bs/issues/201)) ([1a8e24a](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1a8e24a808eeae40a33e64debe25cb4e9e9b4a0e))
* **freight:** extraction wrapper + DMC isolation + CSV freight injector ([cf5fa5f](https://github.com/TUBS-IVS/eqasim-java-bs/commit/cf5fa5f4a1686816c75b086c1412b34b8505341f))
* **mode-choice:** income-elastic monetary-cost utility (consumes householdIncomeEur) ([1b037ef](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1b037efc66d468a698c086d3332b62756faedb08))
* SimWrapper Layer-1 dashboards + project-wide dependency consolidation (2.2.0) ([1976d5c](https://github.com/TUBS-IVS/eqasim-java-bs/commit/1976d5ce9194e245993055f30d38709f432fa743))
* **simwrapper:** flag-gated MATSim SimWrapperModule in braunschweig run ([9178a3e](https://github.com/TUBS-IVS/eqasim-java-bs/commit/9178a3e63d5cf629af48e5598223cc52a55aba6a))
* upgrade to upstream eqasim-java v2.2.0 + braunschweig module (JDK 25) ([f5cf4c7](https://github.com/TUBS-IVS/eqasim-java-bs/commit/f5cf4c76d5338aacb0d6655094a1711edd3e5ab0))


### Bug Fixes

* **analysis:** exclude injected freight agents from person-travel analysis ([03a9194](https://github.com/TUBS-IVS/eqasim-java-bs/commit/03a9194b06f39e93267454f5abe6741469b1a16c))
* **braunschweig:** adapt freight trip extraction to MATSim 2026 package move ([e171055](https://github.com/TUBS-IVS/eqasim-java-bs/commit/e171055fc2748298d20e5da7b506455fd6d85fed))
* **ci:** fall back to GITHUB_TOKEN when the RELEASE secret is undefined ([418cd7b](https://github.com/TUBS-IVS/eqasim-java-bs/commit/418cd7ba67a7e914bf0035ae652226e3a21ac49b))
* **ci:** fall back to GITHUB_TOKEN when the RELEASE secret is undefined ([dbb5125](https://github.com/TUBS-IVS/eqasim-java-bs/commit/dbb51252b8b7febe17c4a79a75b04619c5550279))
* **freight:** KeepLastSelected selector -- DMC forbids ChangeExpBeta globally ([ad5c231](https://github.com/TUBS-IVS/eqasim-java-bs/commit/ad5c23132f64e2c4956fa71d628cdefb1382bac5))

## [2.2.0](https://github.com/eqasim-org/eqasim-java/compare/v2.1.0...v2.2.0) (2026-06-03)


### Features

* automating simulation restarts ([#516](https://github.com/eqasim-org/eqasim-java/issues/516)) ([b86422e](https://github.com/eqasim-org/eqasim-java/commit/b86422e151c66233cd59d7a07eb9994e412c2ec9))
* compress eqasim outputs ([#536](https://github.com/eqasim-org/eqasim-java/issues/536)) ([7d1cd8f](https://github.com/eqasim-org/eqasim-java/commit/7d1cd8f0f570150321d4d06dc551b5c3f1661c19))
* **core:** motorcycles ([#468](https://github.com/eqasim-org/eqasim-java/issues/468)) ([3d4f295](https://github.com/eqasim-org/eqasim-java/commit/3d4f295be36ffa3d6086050f577d5d9eb18ec8ca))
* enable analysis for fully simulated transit ([#546](https://github.com/eqasim-org/eqasim-java/issues/546)) ([b4ff4c4](https://github.com/eqasim-org/eqasim-java/commit/b4ff4c43491f197a5a98e79beb87465550259df6))
* extend schedule by hours and days ([#557](https://github.com/eqasim-org/eqasim-java/issues/557)) ([3fdd03b](https://github.com/eqasim-org/eqasim-java/commit/3fdd03b7418a5f17bf5ebfd170c4bfcd6778411d))
* remove examples package (covered by core now) ([#556](https://github.com/eqasim-org/eqasim-java/issues/556)) ([b9437b2](https://github.com/eqasim-org/eqasim-java/commit/b9437b2a616c9916b681791896f63e8aeab8ebe8))
* replace EqasimVehicleTourConstraint with VehicleTourConstraint ([#541](https://github.com/eqasim-org/eqasim-java/issues/541)) ([584cbc2](https://github.com/eqasim-org/eqasim-java/commit/584cbc25edcf3eabd53cc2a519a418b76c6e1dbf))
* travel time comparison ([#312](https://github.com/eqasim-org/eqasim-java/issues/312)) ([3475b70](https://github.com/eqasim-org/eqasim-java/commit/3475b70c61c421f89800c3547c64d24843c848f3))
* update vdf ([#544](https://github.com/eqasim-org/eqasim-java/issues/544)) ([7ab5b0e](https://github.com/eqasim-org/eqasim-java/commit/7ab5b0e400da8753db3b821f1a3e961dfa4b8053))
* use PersonInitializedEvent in activity analysis ([#551](https://github.com/eqasim-org/eqasim-java/issues/551)) ([2f185ad](https://github.com/eqasim-org/eqasim-java/commit/2f185ad0fd83bdc2483b403f66b9efd65f3520a4))


### Bug Fixes

* **core:** default behaviour for termination replay ([#539](https://github.com/eqasim-org/eqasim-java/issues/539)) ([6bf0131](https://github.com/eqasim-org/eqasim-java/commit/6bf0131de195631b8b42ad53b9d5d34b1f5e48ca))
* release-please on main ([#579](https://github.com/eqasim-org/eqasim-java/issues/579)) ([d44b558](https://github.com/eqasim-org/eqasim-java/commit/d44b55853f411d2316105252e8c9158697c580bb))
* restarting the termination criterion ([#534](https://github.com/eqasim-org/eqasim-java/issues/534)) ([2c849f8](https://github.com/eqasim-org/eqasim-java/commit/2c849f824df969b7588046b5f8b7ef9b7452003d))

## [2.1.0](https://github.com/eqasim-org/eqasim-java/compare/v2.0.0...v2.1.0) (2026-02-10)


### Features

* add additional modes to termination modes ([#470](https://github.com/eqasim-org/eqasim-java/issues/470)) ([1149b14](https://github.com/eqasim-org/eqasim-java/commit/1149b1448029abdc8548654693f00bc61a31d48a))
* additional modes ([#466](https://github.com/eqasim-org/eqasim-java/issues/466)) ([fd31bfe](https://github.com/eqasim-org/eqasim-java/commit/fd31bfee91e083cff73edb80f5919d46a5e07548))
* **core:** standalone mode- and route-choice speed/memory improvements ([#432](https://github.com/eqasim-org/eqasim-java/issues/432)) ([dfff6e8](https://github.com/eqasim-org/eqasim-java/commit/dfff6e8362ddf874cd412c560208c910c737abf5))
* **core:** tool to split/merge populations ([#412](https://github.com/eqasim-org/eqasim-java/issues/412)) ([56adc45](https://github.com/eqasim-org/eqasim-java/commit/56adc459bb34f774a5968c9d9019b273d56fec38))
* decouple crossing penalty and freeflow ([#402](https://github.com/eqasim-org/eqasim-java/issues/402)) ([92588db](https://github.com/eqasim-org/eqasim-java/commit/92588dbf4584d281ebf58eccfd89a3175894ba16))
* downsampling utilities ([#382](https://github.com/eqasim-org/eqasim-java/issues/382)) ([cd156d2](https://github.com/eqasim-org/eqasim-java/commit/cd156d29e3d4453ce0b2a7d20e9fef4f8ba98b96))
* **drt:** remove standalone drt mode when defining feeder ([#469](https://github.com/eqasim-org/eqasim-java/issues/469)) ([6bb55d8](https://github.com/eqasim-org/eqasim-java/commit/6bb55d8ba2ba7959763470beb67b3b292ac2fd22))
* fix routing with turn restrictions ([#440](https://github.com/eqasim-org/eqasim-java/issues/440)) ([0c9a0ab](https://github.com/eqasim-org/eqasim-java/commit/0c9a0abf484414b3f6be14d8c4f5dd5924b0a0e8))
* make ParallelProgress more verbose ([#434](https://github.com/eqasim-org/eqasim-java/issues/434)) ([3acb6ad](https://github.com/eqasim-org/eqasim-java/commit/3acb6ad6110441d3dc6e9b3c024258e3809550a6))
* provide all geographic tools with gpkg output ([#403](https://github.com/eqasim-org/eqasim-java/issues/403)) ([a80a551](https://github.com/eqasim-org/eqasim-java/commit/a80a5517f7ec728658b5f598abacb9f886361bf6))
* **server:** optionally provide path to write the listening port ([#386](https://github.com/eqasim-org/eqasim-java/issues/386)) ([0b79020](https://github.com/eqasim-org/eqasim-java/commit/0b79020b6b1a8dbd81bb40f1aea36fa251609e94))
* set crs for scenarios ([#506](https://github.com/eqasim-org/eqasim-java/issues/506)) ([adcb183](https://github.com/eqasim-org/eqasim-java/commit/adcb183239dcacdc99fa7c03e598e64fbb3bb807))
* streamline freeflow calibration parameters ([#401](https://github.com/eqasim-org/eqasim-java/issues/401)) ([f7f5122](https://github.com/eqasim-org/eqasim-java/commit/f7f51228dcb4134baa9d4425d37146536359fd3c))


### Bug Fixes

* another fix for parallel progress ([#442](https://github.com/eqasim-org/eqasim-java/issues/442)) ([d1c1cd3](https://github.com/eqasim-org/eqasim-java/commit/d1c1cd3c2f0dc0599380dea480dc8f87e0dd6c88))
* auto-delete output directory in standalone applications ([#431](https://github.com/eqasim-org/eqasim-java/issues/431)) ([655fae2](https://github.com/eqasim-org/eqasim-java/commit/655fae2711bf936dd08a9ab5159743fa93452a66))
* **core:** Using EqasimConfigurator to avoid generating generic route in RunIsolateAgent ([#505](https://github.com/eqasim-org/eqasim-java/issues/505)) ([d08ff79](https://github.com/eqasim-org/eqasim-java/commit/d08ff793da165221bc85571ef71142c9843cdb09))
* **emissions:** update detailed vs average lookup behavior ([#394](https://github.com/eqasim-org/eqasim-java/issues/394)) ([d62dca4](https://github.com/eqasim-org/eqasim-java/commit/d62dca4e93ddf56f7c46e78fbd40e914e8cab434))
* **emissions:** update test with valid hbefa keys ([#413](https://github.com/eqasim-org/eqasim-java/issues/413)) ([4d21bbd](https://github.com/eqasim-org/eqasim-java/commit/4d21bbdfe3d248a2d8ffee3b3dc0f58ff8fc08b4))
* first view in parallel progress ([#524](https://github.com/eqasim-org/eqasim-java/issues/524)) ([bd791eb](https://github.com/eqasim-org/eqasim-java/commit/bd791ebbf0cd93c636c06a0660c337008484923d))
* FreeflowConfigurator.apply ([#429](https://github.com/eqasim-org/eqasim-java/issues/429)) ([7f1d48b](https://github.com/eqasim-org/eqasim-java/commit/7f1d48be749bdcb1016e1d9001ef7076a466d0fb))
* improve random seeds in standalone mode choice ([#523](https://github.com/eqasim-org/eqasim-java/issues/523)) ([be94c55](https://github.com/eqasim-org/eqasim-java/commit/be94c55b0310d08847e0b51dd015c3be9bb4e111))
* input parameters for RunAdaptFreespeed ([#428](https://github.com/eqasim-org/eqasim-java/issues/428)) ([9b8cc5a](https://github.com/eqasim-org/eqasim-java/commit/9b8cc5adbdc49e126bb0e420a4f9b8896aee69da))
* make network cutter work with turn restrictions ([#477](https://github.com/eqasim-org/eqasim-java/issues/477)) ([7df856d](https://github.com/eqasim-org/eqasim-java/commit/7df856d983a3247d0e4dcf2e51c81bca1fa7112e))
* Making sure that setting eqasim.useScheduleBasedTransport=false works ([#478](https://github.com/eqasim-org/eqasim-java/issues/478)) ([71a61d7](https://github.com/eqasim-org/eqasim-java/commit/71a61d7ef8e027a22e4b5baef61afd9ea31538be))
* parallel progress state writing ([#439](https://github.com/eqasim-org/eqasim-java/issues/439)) ([8321e3e](https://github.com/eqasim-org/eqasim-java/commit/8321e3ea0834d9f9274c14f2aa2fc6f885c02424))
* progress in standalone mode choice and population router ([#433](https://github.com/eqasim-org/eqasim-java/issues/433)) ([b2006c7](https://github.com/eqasim-org/eqasim-java/commit/b2006c7914e5da7361a5656380ff65a57e0bcc32))
* **RunDownsampling:** allowing seed command line argument ([#488](https://github.com/eqasim-org/eqasim-java/issues/488)) ([de5c396](https://github.com/eqasim-org/eqasim-java/commit/de5c396cdf8d0c5f3fc736854f9c802d56e1ad2e))
* **server:** avoid repeated error on 'other' transit parameters ([#388](https://github.com/eqasim-org/eqasim-java/issues/388)) ([babdc67](https://github.com/eqasim-org/eqasim-java/commit/babdc679b4f23f44e3f6580882c0709e24b367b1))
* **server:** fix display of logging output in maven build ([#389](https://github.com/eqasim-org/eqasim-java/issues/389)) ([1394eb9](https://github.com/eqasim-org/eqasim-java/commit/1394eb949ea896dcfac9605d66b408150e4d3803))
* some compatibility fixes for France ([#525](https://github.com/eqasim-org/eqasim-java/issues/525)) ([1995b11](https://github.com/eqasim-org/eqasim-java/commit/1995b11b1251189399e0df6daa1b425a0044ca16))

## [2.0.0](https://github.com/eqasim-org/eqasim-java/compare/v1.5.0...v2.0.0) (2025-05-08)


### ⚠ BREAKING CHANGES

* scenarios without vehicles will not work anymore

### Features

* [FeederDrt] a more flexible structure for access and egress stop selection ([#258](https://github.com/eqasim-org/eqasim-java/issues/258)) ([83a53fe](https://github.com/eqasim-org/eqasim-java/commit/83a53fe7e947312e6045574427343e0dea6c7031))
* a new scenario cutter without mode choice limitations ([#251](https://github.com/eqasim-org/eqasim-java/issues/251)) ([47417e7](https://github.com/eqasim-org/eqasim-java/commit/47417e77feaee1c4bedd844bfda5ded7de00c25f))
* ability to restrict VDF updates to a shapefile area ([#247](https://github.com/eqasim-org/eqasim-java/issues/247)) ([f3609f0](https://github.com/eqasim-org/eqasim-java/commit/f3609f06d09ce7ea4d18c44f1881c251605155b1))
* add activity analysis ([#260](https://github.com/eqasim-org/eqasim-java/issues/260)) ([f527a86](https://github.com/eqasim-org/eqasim-java/commit/f527a866410398b7bce5446664f5c8c45d6315ab))
* add configurable policies ([#254](https://github.com/eqasim-org/eqasim-java/issues/254)) ([b338bf8](https://github.com/eqasim-org/eqasim-java/commit/b338bf80a303914a93efbb6028ed3f6e25f91f1c))
* add trip and leg inex for stop-to-stop traversal analysis ([#306](https://github.com/eqasim-org/eqasim-java/issues/306)) ([bd7c6c5](https://github.com/eqasim-org/eqasim-java/commit/bd7c6c59d559b7b5b4e3732baa8d2f0f3c57387e))
* adding a sampler for simulated PT vehicle size in switzerland ([#354](https://github.com/eqasim-org/eqasim-java/issues/354)) ([d769d31](https://github.com/eqasim-org/eqasim-java/commit/d769d31d6008e38b770aa8ea48e44a8501abd60a))
* adding the script to run switzerland with vdf ([#319](https://github.com/eqasim-org/eqasim-java/issues/319)) ([8d60d8c](https://github.com/eqasim-org/eqasim-java/commit/8d60d8cab82e1d63a0b7fd518a9241dbb11c614a))
* Adding vehicles to swiss config ([#318](https://github.com/eqasim-org/eqasim-java/issues/318)) ([835e2bb](https://github.com/eqasim-org/eqasim-java/commit/835e2bbe3d21c31eb8dbfc6128545a285abc1eab))
* allowing to create vehicles only in service area ([#243](https://github.com/eqasim-org/eqasim-java/issues/243)) ([3a8b9e7](https://github.com/eqasim-org/eqasim-java/commit/3a8b9e7616623d2f1c58a79a56b6f0c939ec024a))
* analyse stop-to-stop traversals ([#299](https://github.com/eqasim-org/eqasim-java/issues/299)) ([96059cc](https://github.com/eqasim-org/eqasim-java/commit/96059ccf830b0216e34d397bb20f041eac98dc8b))
* compatible with un-mapped transit schedules ([#275](https://github.com/eqasim-org/eqasim-java/issues/275)) ([8dc3328](https://github.com/eqasim-org/eqasim-java/commit/8dc3328f42b3a58dafea0c6dac86d3136d87572e))
* consider leg mode for traversals ([#263](https://github.com/eqasim-org/eqasim-java/issues/263)) ([a9324c7](https://github.com/eqasim-org/eqasim-java/commit/a9324c75bc241bcf22f85d059a3fef7d2fad340c))
* define scenario extent in gpkg for cutting ([#255](https://github.com/eqasim-org/eqasim-java/issues/255)) ([ea96dd7](https://github.com/eqasim-org/eqasim-java/commit/ea96dd701e99e4d28e32018cd9207fcea233bc7a))
* departureId in PublicTransitEvent and in eqasim_pt.csv ([#279](https://github.com/eqasim-org/eqasim-java/issues/279)) ([60520f1](https://github.com/eqasim-org/eqasim-java/commit/60520f109cb0c60a2433b4e3554e3e46a72ecc8b))
* DrtServiceAreaConstraint ([#287](https://github.com/eqasim-org/eqasim-java/issues/287)) ([38a4c7a](https://github.com/eqasim-org/eqasim-java/commit/38a4c7ac93d06cd911890677977ab955d74bcdb1))
* EditConfig can now add and remove parameter sets ([#320](https://github.com/eqasim-org/eqasim-java/issues/320)) ([90a737d](https://github.com/eqasim-org/eqasim-java/commit/90a737dce5adac26843d797fbcb04a45b23aaf1a))
* EditConfig script ([#286](https://github.com/eqasim-org/eqasim-java/issues/286)) ([c7a9346](https://github.com/eqasim-org/eqasim-java/commit/c7a93467f5793994c3b0643ba21b65e1fa9a8e01))
* export network routes to geopackage ([#235](https://github.com/eqasim-org/eqasim-java/issues/235)) ([80fa272](https://github.com/eqasim-org/eqasim-java/commit/80fa272adfac9827e08d3c3d5f3b6283e820abf2))
* export transit stops to gpkg ([#303](https://github.com/eqasim-org/eqasim-java/issues/303)) ([d6c8a77](https://github.com/eqasim-org/eqasim-java/commit/d6c8a7777d1fa5cd89357948d5e7477d4665b6c2))
* exract traversals by mode ([#241](https://github.com/eqasim-org/eqasim-java/issues/241)) ([9644e9b](https://github.com/eqasim-org/eqasim-java/commit/9644e9be63fa2698c3e7886f07cf1b8acae6ef1b))
* Feeder DRT automatically detects DRT service areas and considers them during routing ([#248](https://github.com/eqasim-org/eqasim-java/issues/248)) ([49986d3](https://github.com/eqasim-org/eqasim-java/commit/49986d3ee4d0c5fd8f12e8ac54b58f683afa5932))
* generalize pseudo random errors ([#290](https://github.com/eqasim-org/eqasim-java/issues/290)) ([d4af27e](https://github.com/eqasim-org/eqasim-java/commit/d4af27eb6262c8543f51cf4e3bbc24575b5142aa))
* improve integration of policies ([#291](https://github.com/eqasim-org/eqasim-java/issues/291)) ([d584c71](https://github.com/eqasim-org/eqasim-java/commit/d584c71f6ed915ace2df6cce673321620ed1db82))
* main mode entry in PassengerRideItem ([#244](https://github.com/eqasim-org/eqasim-java/issues/244)) ([9fa3d45](https://github.com/eqasim-org/eqasim-java/commit/9fa3d456ef1b0d1f7f938321ca8497a13f3a9ca0))
* make vdf travel times useable in routing server ([#309](https://github.com/eqasim-org/eqasim-java/issues/309)) ([4393e86](https://github.com/eqasim-org/eqasim-java/commit/4393e86938c80b4900cf89826463c2bc93dc550a))
* minimum iterations ([#304](https://github.com/eqasim-org/eqasim-java/issues/304)) ([9dde302](https://github.com/eqasim-org/eqasim-java/commit/9dde302c5e573c15bba3164347ac4c42340cde35))
* network-modes argument supported in CreateDrtVehicles ([#250](https://github.com/eqasim-org/eqasim-java/issues/250)) ([4477954](https://github.com/eqasim-org/eqasim-java/commit/4477954b9e60c2eba1623d19c65b78e0c1013ff0))
* require vehicles for IDF by default ([#227](https://github.com/eqasim-org/eqasim-java/issues/227)) ([ece4932](https://github.com/eqasim-org/eqasim-java/commit/ece4932ffa8e5c8421b371d2db47f6bd34e1672e))
* routing and isochrone server ([#217](https://github.com/eqasim-org/eqasim-java/issues/217)) ([24e9d71](https://github.com/eqasim-org/eqasim-java/commit/24e9d713796798ea2fca1980b6de7897090951f2))
* script to export link traversals ([#238](https://github.com/eqasim-org/eqasim-java/issues/238)) ([9e76449](https://github.com/eqasim-org/eqasim-java/commit/9e76449a99ac5fe58a45414f3707f632a6086df5))
* separate transit routing costs ([#215](https://github.com/eqasim-org/eqasim-java/issues/215)) ([cc81ec8](https://github.com/eqasim-org/eqasim-java/commit/cc81ec80b5d21db76f7174e2dc8daf90efdb3e42))
* separate travel time recording from general analysis ([#271](https://github.com/eqasim-org/eqasim-java/issues/271)) ([0597c86](https://github.com/eqasim-org/eqasim-java/commit/0597c862f412d586bf635b65b982499a99cae536))
* **server:** optional transit and freespeed calibration functionality ([#264](https://github.com/eqasim-org/eqasim-java/issues/264)) ([f37713d](https://github.com/eqasim-org/eqasim-java/commit/f37713d53d0f20020b41953cd0b04633ebfd8c2d))
* **server:** process requests in batch from a file ([#308](https://github.com/eqasim-org/eqasim-java/issues/308)) ([8aac748](https://github.com/eqasim-org/eqasim-java/commit/8aac7487dedfc0ae9dc3ed370372a742e66c4415))
* **server:** provide leg counts independent of itinerary ([#221](https://github.com/eqasim-org/eqasim-java/issues/221)) ([514572a](https://github.com/eqasim-org/eqasim-java/commit/514572a8ddc8df0b2e0c388e34fd690019519616))
* **server:** specify routing parameters for the whole batch ([#220](https://github.com/eqasim-org/eqasim-java/issues/220)) ([2136a1a](https://github.com/eqasim-org/eqasim-java/commit/2136a1abf3375fa09333be863d0bf64dd235dedc))
* skip scenario check ([#216](https://github.com/eqasim-org/eqasim-java/issues/216)) ([f1af717](https://github.com/eqasim-org/eqasim-java/commit/f1af717654521f5a24dfc229cd990dbd59eb08ea))
* sparse horizon handler for vdf ([#276](https://github.com/eqasim-org/eqasim-java/issues/276)) ([7ed1950](https://github.com/eqasim-org/eqasim-java/commit/7ed1950498ca0f6b73a4540e40de6037af4a682b))
* Standalone Mode Choice as a core functionality and some documentation and refractoring ([#224](https://github.com/eqasim-org/eqasim-java/issues/224)) ([18eb5c3](https://github.com/eqasim-org/eqasim-java/commit/18eb5c3f651904295a6cc4e4bd1acffd9fb59831))
* **StandaloneModeChoice:** passing down extra parameters to simulations + supporting of transit with abstract access ([#265](https://github.com/eqasim-org/eqasim-java/issues/265)) ([9074122](https://github.com/eqasim-org/eqasim-java/commit/9074122cc70e2883f73abec5af10c49facea392d))
* Transit with abstract access ([#214](https://github.com/eqasim-org/eqasim-java/issues/214)) ([640b0c6](https://github.com/eqasim-org/eqasim-java/commit/640b0c6235144c918bd72b043339cab356012615))
* update swiss vdf  ([#343](https://github.com/eqasim-org/eqasim-java/issues/343)) ([ec1a2bf](https://github.com/eqasim-org/eqasim-java/commit/ec1a2bfbaa8347cb1d4e9a2b7a786b19582be604))
* write out legs in standalone mode choice ([#270](https://github.com/eqasim-org/eqasim-java/issues/270)) ([feb5793](https://github.com/eqasim-org/eqasim-java/commit/feb57932b28bd905803498d51bf5d959a2cd57d6))


### Bug Fixes

* adapt to new way of configuring link speed calculator ([#273](https://github.com/eqasim-org/eqasim-java/issues/273)) ([74befe8](https://github.com/eqasim-org/eqasim-java/commit/74befe8991ba068645826ffcebd588a66a6727f5))
* adding new mode to DMC cached modes ([#252](https://github.com/eqasim-org/eqasim-java/issues/252)) ([d858ce6](https://github.com/eqasim-org/eqasim-java/commit/d858ce64988e1c9590fc3b5241a1eab200830a75))
* attributes in legs rather than in interaction activities ([#245](https://github.com/eqasim-org/eqasim-java/issues/245)) ([0c9a6c6](https://github.com/eqasim-org/eqasim-java/commit/0c9a6c6581b5a6cde16f6c14e3ef5859b853b8c3))
* broken leg index counter ([#229](https://github.com/eqasim-org/eqasim-java/issues/229)) ([73ac087](https://github.com/eqasim-org/eqasim-java/commit/73ac087222823f94fa1abd4ea2d7e46d2239f286))
* correct writing of accessTransitStopId, ref eqasim-org/eqasim-java[#316](https://github.com/eqasim-org/eqasim-java/issues/316) ([#317](https://github.com/eqasim-org/eqasim-java/issues/317)) ([492c2d6](https://github.com/eqasim-org/eqasim-java/commit/492c2d67cad106c814fe8bf56bde2af1479c27cf))
* enable activity listener ([#296](https://github.com/eqasim-org/eqasim-java/issues/296)) ([b3e7319](https://github.com/eqasim-org/eqasim-java/commit/b3e73194154da6a000f4fb54ec2183e6fc940470))
* external inlinks for LTZ policy ([#295](https://github.com/eqasim-org/eqasim-java/issues/295)) ([7734704](https://github.com/eqasim-org/eqasim-java/commit/773470412839d4dd14b9c0156629ebb659f5e077))
* failsafe stop traversals ([#305](https://github.com/eqasim-org/eqasim-java/issues/305)) ([09ee4cc](https://github.com/eqasim-org/eqasim-java/commit/09ee4cced4186c1305a36f345cd5d102a4a2a9a0))
* handling already existing optional config groups ([#267](https://github.com/eqasim-org/eqasim-java/issues/267)) ([6abc3a3](https://github.com/eqasim-org/eqasim-java/commit/6abc3a37bfb29941d951a5a0565234e34e0a2c34))
* move emission tests to core ([#211](https://github.com/eqasim-org/eqasim-java/issues/211)) ([35a595b](https://github.com/eqasim-org/eqasim-java/commit/35a595b761e6b2363a598d3ebfd7a4157caeb020))
* only initialize SpeedyALT data once ([#222](https://github.com/eqasim-org/eqasim-java/issues/222)) ([68333f4](https://github.com/eqasim-org/eqasim-java/commit/68333f4ac34ff9a3e0198b72d87e1963218d80b2))
* preventing the summing of two error terms in FeederDrtUtilityEstimator ([#246](https://github.com/eqasim-org/eqasim-java/issues/246)) ([a68ff1a](https://github.com/eqasim-org/eqasim-java/commit/a68ff1a976eaf596de4bf0c3c3712a211701b9be))
* properly considering the --plans-path argument ([#261](https://github.com/eqasim-org/eqasim-java/issues/261)) ([dc15b31](https://github.com/eqasim-org/eqasim-java/commit/dc15b3164402dcf2c9a2ef1c01769673430f92e3))
* properly filtering links inside area of interest ([#297](https://github.com/eqasim-org/eqasim-java/issues/297)) ([14df7ba](https://github.com/eqasim-org/eqasim-java/commit/14df7ba204252289ce0cca4dabf0ee018e2d3c50))
* properly write leg mode for traversals ([#298](https://github.com/eqasim-org/eqasim-java/issues/298)) ([2041c67](https://github.com/eqasim-org/eqasim-java/commit/2041c67d36fc1b37af5ffb17aa663c2943e51ba9))
* regex expression ([#249](https://github.com/eqasim-org/eqasim-java/issues/249)) ([d36be2e](https://github.com/eqasim-org/eqasim-java/commit/d36be2e9af0f64066120a7e1a416cabda0a9f014))
* RunAdaptConfig ([#302](https://github.com/eqasim-org/eqasim-java/issues/302)) ([f2563dd](https://github.com/eqasim-org/eqasim-java/commit/f2563dd6bcf499ce38e592a01758a840e5800c85))
* **server:** add eqasim raptor config group ([#223](https://github.com/eqasim-org/eqasim-java/issues/223)) ([a1bbe91](https://github.com/eqasim-org/eqasim-java/commit/a1bbe91e8a5a5e0ce77b04da00babc5ad69ec622))
* **server:** fix problem when setting use-transit false ([#310](https://github.com/eqasim-org/eqasim-java/issues/310)) ([ed0322b](https://github.com/eqasim-org/eqasim-java/commit/ed0322bb8b4f9f43a9cd90268e5507221b301597))
* **server:** shutdown thread pool at end ([#311](https://github.com/eqasim-org/eqasim-java/issues/311)) ([f829cdb](https://github.com/eqasim-org/eqasim-java/commit/f829cdb8b690c1107998ff02629a416e445adf2b))
* using leg travel times when possible ([#234](https://github.com/eqasim-org/eqasim-java/issues/234)) ([d179e3c](https://github.com/eqasim-org/eqasim-java/commit/d179e3c29bb48c1b059408b1f3aa027fb64e4c7e))
* various fixes for vdf ([#274](https://github.com/eqasim-org/eqasim-java/issues/274)) ([d73625f](https://github.com/eqasim-org/eqasim-java/commit/d73625f3107e878db8d065c6d6947b5f06f6db91))

## Historical changelog

- Improve Emissions tools in order to handle unknown Osm highway tag values when mapping HBEFA road types
- add configurable policies for IDF
- Introduce `travelTimeRecordingInterval` config option that decouples travel time writing from general analysis
- Add eqasim_activities.csv for analysis
- The cutters now take a GeoPackage file as an alterative to a ShapeFile
- Emissions tools have been moved to core package (from ile_de_france)
- Switched to MATSim 2025 (PR)
- In switzerland one can now switch off vehicles waiting to enter traffic
- In swiss module: adjusted the adapt config to allow parametrizing capacity factors and freight in config
- In swiss module: added vehicles to chonfig
- In swiss module: adding the possibility to run a simulation with VDF 
- Adding Zurich model
- adding config comments for some parameters

**1.5.0**

- Add terminaton criterion
- Several cleanups in the recent commits
- Updated to MATSim 15
- Improve emissions tools and add tests
- Add support for multi-stage taxi trips in Sao Paulo
- fix: make compatible with downstream population pipelines
- Ensure outside activity id doesn't already exist
- Network-based (car) routing now generates access and egress walk legs
- Convert initial-routing only-walk legs to actual walk (instead of transit)
- Don't put activities on motorway/trunk/link in the network
- Updated to MATSim 14
- Isolated the mode choice model in a standalone runnable script
- Fixed LegIndex count between iterations in legs analysis
- Improved batch routing tools
- Allow boolean values in parameter definition
- Added stop area to transit leg analysis output
- Improve functionality of routing tools to set utilities in detail
- Fix bug in EqasimTransitQSimModule: first check if EqasimConfigGroup has TransitEngineModule before removing it
- Updated config option from `eqasim.tripAnalysisInterval` to `eqasim.analysisInterval`
- Automatically produce analysis output for legs and public transport information
- Move analysis classes to `org.eqasim.core.analysis.run`
- Add option for configuring custom activities in the Switzerland config file
- Add air pollution emissions computation and analysis
- Add fixed epsilon functionality
- Transform scenario configurators to proper classes (formerly static methods)
- Set routing parameter for waiting time in Île-de-France to -1.0
- Allow cutter to process events to (1) perform routing based on recorded travel time, and (2) find crossing points based on the actual link enter/leave times of a previous simulation
- Simplify cutting by introducing `--plans-path` option which is interpreted as relative to CWD
- Location assignment functionality for scenario preparation functionality has been removed. A more advanced is used in the upstream Python pipelines for scenario generation.
- Add volume-delay function module
- Add routing utilities based on scenarios
- Fix bug in plan to CSV conversion when arrival activity start time is not set
- Make use of new convergence markers in MATSim
- Change trips output file name to `eqasim_trips.csv`
- Port analysis code from AMoDeus to DRT example
- Add example how to treat rejections in the examples

**1.3.1**

- Removed unmaintained Auckland scenario (check *v1.3.0* to recover)
- Fix certificate issues while generating shaded jar
- Shift to packagecloud
- Shift to Github Actions for testing

**1.3.0**

- Updated `examples` with an example for running DRT in the Corsica test scenario
- Remove `automated_vehicles` module, `drt` should be used now
- Update MATSim to version `13.0`
- Bugfix: `RecordedTravelTime::readFromEvents` was not actually reading events.

**1.2.1**

- Consider link / facility coordinates in plan-based trip analysis if network / facilities are provided
- Bugfix: Rare issue in `EqasimTransitEngine` leading to inconsistent ordering of event times
- Homefinder is updated in SF, LA, and SP. It is now in eqasim
- Added business activity in LA and adapted config file accordingly
- Recalibrated parameters and udpated car costs in SP
- In SP run script we currently make car->walk to allow to reach equilibrium
- SP config is updated

**1.2.0**

- Properly perform mode choice for "free" activity chains or those which do not start or end with "home"
- Added Corsica unit test case for running simulation and cutting French scenarios
- Remove `EnrichedTransitRoute` and use default `TransitPassengerRoute`
- Enable support for network-based public transport simulation by setting `eqasim.useScheduleBasedTransport` to `false` (it is activated by default)

**1.1.0**

- Cutter: Cut transit routes with only *one* stop are not included anymore
- `ModularUtilityEstimator` -> `ModalUtilityEstimator`
- Removed `UniversalTourFinder` in favor of well-configured `ActivityTourFinder`
- Introduction of routed_distance (in contrary to Euclidean distance) and vehicle_distance (all distance covered link by link) into the trip analysis. Changed header, e.g. `preceding_purpose` and `following_purpose`, `euclidean_distance`
- Update to *MATSim 12.0*

**1.0.6**

- Set default mode choice rate to 5%
- Set default iterations to 60
- Consolidate validated Île-de-France simulation
- Fix: Updating geotools repository
- Fix: Correct cutting of public transit lines
- Fix: Consider special "parallel link" cases for network route cutting
- Remove bike from Sao Paulo
- Add Los Angeles and San Francisco
- Add possibility to choose modes to RunPopulationRouting
- Bugfix: EnrichedTransitRoutingModule wrote wrong link and facilities in "pt interaction" activities, which lead to problems when cutting the population
- Bugfix: Added non-default estimators for car to SF and LA
- Bugfix: Chnaged utility functions in SF to WTP space
- Added additional constraints in SF (walk and car_passenger)
- Fixed files read for Cost Parameters in LA and SF
- Added new version of sao paulo

**1.0.5**

- Fix transit_walk detection in EqasimMainModeIdentifier

**1.0.4**

- Update Auckland parameters
- Add deployment target for Maven

**1.0.3**

- Add custom MainModeIdentifier
- Bugfix: Shape extent did not cut teleportation trips properly
- Fix analysis interval for trip analysis
- Make AvCostWriter close file on shutdown
- Disable calibration output by default (since reference data is not always available)
- Add iml and idea to gitignore
- Add calibration utilities
- Improve code structure of the choice models in `core` and `switzerland`
- Improve trips analysis with PersonFilter and give access to other modules if present
- Add analysis of trips via config file
- Add better support for command line parameters
- Bugfix: Utility calculation for car/pt did not consider cost
- Add interpolation for AV cost calculation and output
- Add `fleet-size` parameter to Zurich/AV example
- Add `examples` package to demonstrate integration of multiple eqasim modules
- Add `automated_vehicles` package for integration with `av` package version `1.0.0`
- Add trip analysis
- Switch DiscreteModeChoice to version 1.0.7

**1.0.2**

- Add tools for ÖV Güteklasse to Switzerland scenario
- Add Sé shape file

**1.0.1**

- Modularize mode choice via injection and configuration

**1.0.0**

- Initial version
