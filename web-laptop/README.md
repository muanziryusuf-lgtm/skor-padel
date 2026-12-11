# Skor Padel versi PC / laptop (v1.24)

Server Go kecil + papan skor web (tampilan sama dengan aplikasi HP v1.24).
Logika skor (`match.go`) dan pembawa acara (`announcer.go`) disalin dari `Match.java` / `Announcer.java`.

Build (kunci Speko hanya diberikan saat build, jangan pernah di-commit):

    GOOS=windows GOARCH=amd64 go build -trimpath -ldflags "-s -w -X main.spekoKey=$SPEKO_KEY" -o SkorPadel-Windows.exe .

Audio `static/audio/*.mp3` dan `static/names/*.mp3` dibuat dari `res/raw/*.ogg` dengan ffmpeg.
Ikon/versi Windows: `go-winres make --arch amd64,386` (hasil `rsrc_windows_*.syso`).
Data saat jalan: folder `SkorPadel-data/` di samping program.
