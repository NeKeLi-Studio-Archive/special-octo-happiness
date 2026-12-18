# TikTok Live -> Minecraft Java 26.3 (Fabric)

Reaguj w Minecraftcie na czat, prezenty, followy i lajki z TikTok LIVE.

* **Mod Fabric** - wykonuje komendy w grze (potwory, itemy, napisy na ekranie, czasteczki, dzwieki).
* **Mostek + nakladka (`bridge/`)** - laczy sie z TikTok LIVE, a pod `http://127.0.0.1:8765/` serwuje
  **nakladke z animacjami** dla prezentow (do OBS / TikTok LIVE Studio).

## Pobieranie (bez budowania)
Wejdz w zakladke **Releases** tego repo i pobierz:
* `tiktoklive-1.0.0.jar` -> do `.minecraft/mods/` (potrzebny tez Fabric API)
* `tiktoklive-bridge.zip` -> rozpakuj gdziekolwiek

## Wymagania
Minecraft Java 26.3, Fabric Loader 0.20.1+, Fabric API 0.169.0+26.3, Java 25, Node.js 18+.

## Uruchomienie
1. `cd bridge && npm install && npm start`
2. Odpal Minecrafta, wejdz do swiata, wpisz `/tiktok connect twoj_nick` (live musi byc wlaczony).
3. Nakladka: dodaj w OBS **Zrodlo -> Przegladarka** z adresem `http://127.0.0.1:8765/`
   (szerokosc 1080, wysokosc 1920 dla pionowego live'a; tlo jest przezroczyste).
   Test bez live'a: otworz `http://127.0.0.1:8765/?test` i klikaj klawisz **T**.

## Animacje
**Na streamie (nakladka)** - plik `bridge/overlay/animations.json`. Dla kazdego prezentu mozesz ustawic
animacje (`bounce|spin|zoom|slide|shake|float`), tekst, kolor, rozmiar, czas, wlasny obrazek/GIF/wideo
(wrzuc do `bridge/overlay/media/` i wpisz nazwe pliku w `media`) oraz dzwiek (`sound`).
Bez wlasnego pliku pokazuje sie ikona prezentu z TikToka.

**W grze** - `config/tiktoklive.json` (`onGift`): napisy `title`, czasteczki `particle`, dzwieki `playsound`
i dowolne inne komendy. Nazwa prezentu musi byc dokladnie jak na TikToku (np. `Rose`).
Placeholdery: `{user} {nickname} {comment} {gift} {count} {coins}`. Po zmianie: `/tiktok reload`.

## Budowanie samemu
    ./gradlew build        (Windows: gradlew.bat build)  ->  build/libs/tiktoklive-1.0.0.jar

## Wydanie nowej wersji
    git tag v1.0.1
    git push origin v1.0.1
GitHub Actions zbuduje jar i dolaczy go do Release automatycznie.

## Uwagi
* To nieoficjalna metoda (reverse engineering). Gdy TikTok cos zmieni: `cd bridge && npm update tiktok-live-connector`.
* Komenda `/tiktok` dziala tylko z konsoli lub w singleplayerze.
