# How often the lyrics are found (2026-12-10)

192 well-known songs (`songs.csv`, 32 per language) sent through the mod's own title cleaning, LRCLIB and NetEase clients
and `FallbackSource`, by `FoundRateRunner`. "both" is what a player gets. "wrong" is the runner's guess: the record's
title, singer or length doesn't look like the song (see the notes below, not all are real).

To run it again (asks the real sites, at most one request a second each):
`SKYLYRICS_FOUND_RATE=1 ./gradlew :1.21.11:test --tests '*FoundRateRunner' --rerun`; results land in `build/found-rate/`.

## With the Traditional Chinese fix

| source | language | synced | plain only | instrumental | missing | wrong | error | songs |
|---|---|---|---|---|---|---|---|---|
| lrclib | en | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| lrclib | es | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| lrclib | pt | 30 | 0 | 0 | 2 | 0 | 0 | 32 |
| lrclib | ja | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| lrclib | ko | 30 | 0 | 0 | 2 | 0 | 0 | 32 |
| lrclib | zh | 28 | 0 | 0 | 4 | 0 | 0 | 32 |
| lrclib | all | 184 | 0 | 0 | 8 | 0 | 0 | 192 |
| netease | en | 29 | 0 | 0 | 2 | 1 | 0 | 32 |
| netease | es | 29 | 0 | 0 | 3 | 0 | 0 | 32 |
| netease | pt | 12 | 0 | 0 | 19 | 1 | 0 | 32 |
| netease | ja | 22 | 0 | 0 | 6 | 4 | 0 | 32 |
| netease | ko | 21 | 0 | 0 | 5 | 6 | 0 | 32 |
| netease | zh | 18 | 0 | 0 | 10 | 4 | 0 | 32 |
| netease | all | 131 | 0 | 0 | 45 | 16 | 0 | 192 |
| both | en | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| both | es | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| both | pt | 31 | 0 | 0 | 1 | 0 | 0 | 32 |
| both | ja | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| both | ko | 31 | 0 | 0 | 0 | 1 | 0 | 32 |
| both | zh | 29 | 0 | 0 | 2 | 1 | 0 | 32 |
| both | all | 187 | 0 | 0 | 3 | 2 | 0 | 192 |

Of the 2 "wrong" in "both": one is right (밤편지 by 아이유, recorded as IU), one is a cover singer's copy (說好不哭).
So 188 of 192 show the right song's synced lyrics, 1 a cover's, 3 nothing.

Of NetEase's 16 "wrong": 6 are the right song under another spelling of the singer (Kenshi Yonezu = 米津玄師 and the like),
10 are another singer's copy, taken because the length matches (several are titled 翻自, "cover of").

## Before and after the fix

Both runs below use the song lengths as first written; 12 of them turned out to be badly off, which read as misses and
"wrong" (the lengths in `songs.csv` are now the ones the two sites report, which the table above uses).

Before:

| source | language | synced | plain only | instrumental | missing | wrong | error | songs |
|---|---|---|---|---|---|---|---|---|
| lrclib | en | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| lrclib | es | 31 | 0 | 0 | 1 | 0 | 0 | 32 |
| lrclib | pt | 23 | 0 | 0 | 5 | 4 | 0 | 32 |
| lrclib | ja | 30 | 0 | 0 | 1 | 1 | 0 | 32 |
| lrclib | ko | 30 | 0 | 0 | 2 | 0 | 0 | 32 |
| lrclib | zh | 27 | 0 | 0 | 4 | 1 | 0 | 32 |
| lrclib | all | 173 | 0 | 0 | 13 | 6 | 0 | 192 |
| netease | en | 29 | 0 | 0 | 2 | 1 | 0 | 32 |
| netease | es | 29 | 0 | 0 | 3 | 0 | 0 | 32 |
| netease | pt | 9 | 0 | 0 | 23 | 0 | 0 | 32 |
| netease | ja | 20 | 0 | 0 | 8 | 4 | 0 | 32 |
| netease | ko | 21 | 0 | 0 | 5 | 6 | 0 | 32 |
| netease | zh | 9 | 0 | 0 | 18 | 5 | 0 | 32 |
| netease | all | 117 | 0 | 0 | 59 | 16 | 0 | 192 |
| both | en | 32 | 0 | 0 | 0 | 0 | 0 | 32 |
| both | es | 31 | 0 | 0 | 1 | 0 | 0 | 32 |
| both | pt | 23 | 0 | 0 | 5 | 4 | 0 | 32 |
| both | ja | 30 | 0 | 0 | 1 | 1 | 0 | 32 |
| both | ko | 31 | 0 | 0 | 0 | 1 | 0 | 32 |
| both | zh | 27 | 0 | 0 | 4 | 1 | 0 | 32 |
| both | all | 174 | 0 | 0 | 11 | 7 | 0 | 192 |

After: NetEase synced 117 -> 125 (Chinese 9 -> 17), both synced 174 -> 175; two songs found by no site are now found
(句號 right, 說好不哭 a cover's copy).

## Misses left

- Chinese YouTube titles, `Artist【Song English】Official MV`: both in the list failed on both sites.
- `Shallow Now (Juntos)`: neither site has it under that name (the name in the list may be off).
- `Melim - Meu Abrigo (Clipe Oficial)`: the Portuguese video words stay in the title, so LRCLIB finds nothing.
- NetEase takes covers by other singers when the length fits (matters when LRCLIB lacks a song or is down).
- NetEase has no lyrics for most Brazilian songs and does not carry Jay Chou's own recordings.
