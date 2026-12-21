# Merge SHA map: PR number to the merge commit now on `main`

Written 2026-12-21 on the operator's word (handle-open, option 1). The history of `main` was rewritten after most landings were recorded, so the merge SHA a landing record cites is not, for most of them, a commit on `main`. The PR number in each record is unchanged and names one squash commit whose subject ends `(#N)`. This file maps each PR to that commit; the landing records are left as written.

Resolved against `origin/main` at `7a5d9a50ec48961c35c6df1a3797b20cb74eb521`. Method: `git log origin/main --grep '(#N)$'`, exactly one match per PR. `on main` says whether the SHA the record cites is an ancestor of `origin/main` (`yes` means the record's SHA is already right).

| Plan | PR | SHA recorded in landings/{plan}.md | Merge commit now on `main` | Recorded SHA on `main` |
|---|---|---|---|---|
| PLAN-AR-01 | #861 | `138690b86` | `71677d8f5` (`71677d8f5e37d21c8dc8684258649c2e24c8b7d5`) | no |
| PLAN-AR-02 | #924 | `fd7a2947e` | `bd47826cd` (`bd47826cdaedbaf194a7bd6648525403fabc7080`) | no |
| PLAN-AR-03 | #985 | `012be969f` | `a66a5e2ec` (`a66a5e2ec21f89ce8519c13b9ebcb9a6ea0cf261`) | no |
| PLAN-AR-04 | #863 | `6fa4bed59` | `7714e78ce` (`7714e78ce38538d682b62e053235451b7579111a`) | no |
| PLAN-AR-05 | #883 | `22b336231` | `eb2af5c4f` (`eb2af5c4f375125f0f01127bccc187a130544b5e`) | no |
| PLAN-AR-06 | #955 | `c49620c4c` | `d6fea8164` (`d6fea816450a228280981190cb2f3d1abd4733b3`) | no |
| PLAN-AR-07 | #932 | `4d9590745` | `f80b48f00` (`f80b48f003b0418d3d7dee109c68c1030e7c2ffd`) | no |
| PLAN-AR-08 | #1001 | `ab102e91f` | `64324112a` (`64324112a38e18baf9d716a3ff1cbbbeec31c797`) | no |
| PLAN-AR-09 | #940 | `f1380c442` | `4ab10faaf` (`4ab10faafd3afa0de4c7ac9fbb6041f92d221f1b`) | no |
| PLAN-AR-10 | #904 | `916879e4d` | `4f86158e8` (`4f86158e88356824c0356fe3fad3785c766625cd`) | no |
| PLAN-AR-11 | #1026 | `79a69ce83` | `3e450add9` (`3e450add967eada6502066febadec5635ce8da50`) | no |
| PLAN-AR-12 | #876 | `147c62098` | `79a454ea4` (`79a454ea4851884238954c022b72b502d13b7a32`) | no |
| PLAN-AR-13 | #896 | `7e80ec14f` | `c87e3cf21` (`c87e3cf21cffbcfa6bac7ca03dda0af8eef5f35c`) | no |
| PLAN-AR-14 | #893 | `fd12d2810` | `7fa839d34` (`7fa839d34c42c89b668cfbd6eccb247b471fd7f6`) | no |
| PLAN-AR-15 | #1040 | `1e7c6c616` | `ce51f6afd` (`ce51f6afd84859507b090981084a08ea644e7857`) | no |
| PLAN-AR-15 | #1047 | `b91f8c75e` | `f144925a9` (`f144925a905bc2afcc5c0d8308cb3f82e4b93708`) | no |
| PLAN-AR-16 | #993 | `02f83ff4f` | `a13fcb472` (`a13fcb472a4d62abe3bff7abeb61ae92c05cf1e7`) | no |
| PLAN-AR-17 | #1049 | `5d89d139f` | `da03c637d` (`da03c637d79fbf6343ac942b466a7b08b0d9ea16`) | no |
| PLAN-AR-18 | #1100 | `8165b13ec` | `8165b13ec` (`8165b13ec59aefdc49de86de6ff2cbe3a8d9c568`) | yes |
| PLAN-AR-19 | #1080 | `f3d600dcc` | `510533201` (`510533201631aff601c850a7bd09c48136f22366`) | no |
| PLAN-AR-20 | #1066 | `5d640e976` | `3596ae890` (`3596ae89023343ce35019606f3060956f0df6f7b`) | no |
| PLAN-AR-21 | #1090 | `391af3ae9` | `391af3ae9` (`391af3ae9ff52cffba04d88bfb1b14111d837453`) | yes |
| PLAN-AR-22 | #1108 | `e7d791691` | `e7d791691` (`e7d79169194dc38f82aac7a2389502832fc2c287`) | yes |
| PLAN-AR-25 | #1111 | `77d48b3d4` | `77d48b3d4` (`77d48b3d4a05547b344d55e39e924e108a9b9151`) | yes |

A verdict anchor, a `git show` or a diff of a landing reads the right-hand SHA here, never the one in the record. New landings carry a SHA on `main` and need no row; add one only if the history is rewritten again.
