// Skor Padel versi PC / laptop (v1.24): server kecil + papan skor di browser (Chrome/Edge mode aplikasi).
package main

import (
	"bytes"
	"embed"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"

	qrcode "github.com/skip2/go-qrcode"
)

const version = "1.24"

//go:embed static
var staticFS embed.FS

// Diisi saat build: -ldflags "-X main.spekoKey=..." (tidak pernah disimpan di kode sumber).
var spekoKey = ""

type Settings struct {
	VoiceMode int  `json:"voiceMode"` // 0 pembawa acara, 1 suara laptop, 2 tanpa suara
	Fx        bool `json:"fx"`
	Lang      int  `json:"lang"`
}

// Saved = isi SkorPadel-data/skor.json
type Saved struct {
	Match      *Match   `json:"match"`
	Names      [2]string `json:"names"`
	Settings   Settings `json:"settings"`
	Swapped    bool     `json:"swapped"`
	Comments   [3]string `json:"comments"`
	TimerBase  int64    `json:"timerBase"`  // ms terkumpul
	TimerStart int64    `json:"timerStart"` // unix ms saat mulai jalan, 0 = berhenti
	TimerPause bool     `json:"timerPaused"`
	Undo       []*Match `json:"undo"`
}

type View struct {
	Names         [2]string `json:"names"`
	PointText     [2]string `json:"pointText"`
	Games         [2]int    `json:"games"`
	Sets          [2]int    `json:"sets"`
	Status        string    `json:"status"`
	History       string    `json:"history"`
	SetLabel      string    `json:"setLabel"`
	Server        int       `json:"server"`
	Winner        int       `json:"winner"`
	CanUndo       bool      `json:"canUndo"`
	NameAudio     [2]string `json:"nameAudio"`
	NameState     [2]string `json:"nameState"`
	NameErr       [2]string `json:"nameErr"`
	Rule          string    `json:"rule"`
	BestOf        int       `json:"bestOf"`
	SuperTieBreak bool      `json:"superTieBreak"`
	Settings      Settings  `json:"settings"`
	RemoteURL     string    `json:"remoteUrl"`
	Seq           int64     `json:"seq"`
	Recordable    bool      `json:"recordable"`
	Swapped       bool      `json:"swapped"`
	Fault         int       `json:"fault"`
	Comments      [3]string `json:"comments"`
	CommentAudio  [3]string `json:"commentAudio"`
	CommentState  [3]string `json:"commentState"`
	TimerMs       int64     `json:"timerMs"`
	TimerRun      bool      `json:"timerRun"`
	Version       string    `json:"version"`
}

type Msg struct {
	Type  string `json:"type"`
	State *View  `json:"state"`
	Cue   *Cue   `json:"cue,omitempty"`
}

var (
	mu        sync.Mutex
	S         Saved
	fault     int
	seq       int64
	dataDir   string
	namesDir  string
	clients   = map[chan []byte]bool{}
	lastMsg   []byte
	lastCue   int64
	recBusy   = map[string]bool{}
	recErr    = map[string]string{}
	remoteURL string
	lastSeen  = time.Now()
	quitCh    = make(chan bool, 1)
)

func now() int64 { return time.Now().UnixMilli() }

func slug(name string) string {
	s := strings.ToLower(name)
	s = regexp.MustCompile(`[^a-z0-9]+`).ReplaceAllString(s, "_")
	s = strings.Trim(s, "_")
	if len(s) > 60 {
		h := int32(0)
		for _, r := range strings.TrimSpace(name) {
			h = 31*h + int32(r)
		}
		s = s[:60] + "_" + strconv.FormatUint(uint64(uint32(h)), 16)
	}
	return s
}

// audio nama/komentar: folder data dulu, lalu rekaman bawaan
func voiceURL(text string) string {
	s := slug(text)
	if s == "" {
		return ""
	}
	for _, ext := range []string{".mp3", ".wav"} {
		if st, err := os.Stat(filepath.Join(namesDir, s+ext)); err == nil && st.Size() > 100 {
			return "/names/" + s + ext + "?v=" + strconv.FormatInt(st.ModTime().Unix(), 36)
		}
	}
	if _, err := fs.Stat(staticFS, "static/names/"+s+".mp3"); err == nil {
		return "/names/" + s + ".mp3"
	}
	return ""
}

func voiceState(text string) (string, string) {
	if strings.TrimSpace(text) == "" {
		return "", ""
	}
	if voiceURL(text) != "" {
		return "ready", ""
	}
	s := slug(text)
	if recBusy[s] {
		return "recording", ""
	}
	if e, ok := recErr[s]; ok {
		return "error", e
	}
	return "", ""
}

func timerMs() int64 {
	if S.TimerStart > 0 {
		return S.TimerBase + max(0, now()-S.TimerStart)
	}
	return S.TimerBase
}
func startTimer() {
	if S.TimerStart == 0 {
		S.TimerStart = now()
	}
}
func stopTimer() {
	if S.TimerStart > 0 {
		S.TimerBase = timerMs()
		S.TimerStart = 0
	}
}

func view() *View {
	m := S.Match
	v := &View{Names: S.Names, Games: m.Games, Sets: m.Sets, Server: m.CurrentServer(), Winner: m.Winner,
		CanUndo: len(S.Undo) > 0, Rule: m.Rule(), BestOf: m.BestOf, SuperTieBreak: m.SuperTieBreak,
		Settings: S.Settings, RemoteURL: remoteURL, Seq: seq, Recordable: spekoKey != "", Swapped: S.Swapped,
		Fault: fault, Comments: S.Comments, TimerMs: timerMs(), TimerRun: S.TimerStart > 0, Version: version}
	for i := 0; i < 2; i++ {
		v.PointText[i] = m.PointText(i)
		v.NameAudio[i] = voiceURL(S.Names[i])
		v.NameState[i], v.NameErr[i] = voiceState(S.Names[i])
	}
	for k := 0; k < 3; k++ {
		v.CommentAudio[k] = voiceURL(S.Comments[k])
		v.CommentState[k], _ = voiceState(S.Comments[k])
	}
	v.Status = m.StatusText()
	switch {
	case m.IsOver():
		v.SetLabel = "SELESAI"
	case m.SuperTb:
		v.SetLabel = "SUPER TB"
	default:
		v.SetLabel = "SET " + strconv.Itoa(m.CurrentSetNumber())
	}
	var parts []string
	for _, h := range m.History {
		parts = append(parts, SetLabel(h))
	}
	v.History = strings.Join(parts, "  |  ")
	return v
}

func save() {
	b, _ := json.MarshalIndent(S, "", " ")
	tmp := filepath.Join(dataDir, "skor.json.tmp")
	if os.WriteFile(tmp, b, 0644) == nil {
		os.Rename(tmp, filepath.Join(dataDir, "skor.json"))
	}
}

func load() {
	S = Saved{Match: NewMatch(), Names: [2]string{"TIM A", "TIM B"}, Settings: Settings{VoiceMode: 0, Fx: true}}
	b, err := os.ReadFile(filepath.Join(dataDir, "skor.json"))
	if err != nil {
		return
	}
	var s Saved
	if json.Unmarshal(b, &s) == nil && s.Match != nil {
		if s.Match.BestOf == 0 {
			s.Match.BestOf = 3
		}
		S = s
	}
}

// broadcast: kirim state (dan suara) ke semua layar. Harus dipanggil dengan mu terkunci.
func broadcast(c *Cue) {
	seq++
	msg := Msg{Type: "state", State: view(), Cue: c}
	b, _ := json.Marshal(msg)
	lastMsg = b
	for ch := range clients {
		select {
		case ch <- b:
		default:
		}
	}
}

func named() [2]bool {
	return [2]bool{strings.TrimSpace(S.Names[0]) != "", strings.TrimSpace(S.Names[1]) != ""}
}

func pushUndo() {
	S.Undo = append(S.Undo, S.Match.Copy())
	if len(S.Undo) > 300 {
		S.Undo = S.Undo[1:]
	}
}

func scorePoint(team int, doubleFault bool) *Cue {
	m := S.Match
	if m.IsOver() {
		return nil
	}
	pushUndo()
	before := m.Copy()
	m.AddPoint(team)
	fault = 0
	if m.IsOver() {
		stopTimer()
	} else if !S.TimerPause {
		startTimer()
	}
	c := CueAfterPoint(before, m, team, named())
	if doubleFault {
		c.Clips = append([]string{"dfault"}, c.Clips...)
	}
	c.Say = SayAfterPoint(before, m, team, S.Names, S.Settings.Lang)
	if doubleFault {
		c.Say = "Double fault! " + c.Say
	}
	return c
}

type Cmd struct {
	Cmd           string    `json:"cmd"`
	Team          int       `json:"team"`
	Names         []string  `json:"names"`
	Rule          string    `json:"rule"`
	BestOf        int       `json:"bestOf"`
	SuperTieBreak bool      `json:"superTieBreak"`
	Settings      *Settings `json:"settings"`
	Swapped       *bool     `json:"swapped"`
	K             int       `json:"k"`
	Text          string    `json:"text"`
}

func command(c Cmd) {
	mu.Lock()
	defer mu.Unlock()
	var cue *Cue
	en := S.Settings.Lang == 1
	team := c.Team
	if team != 1 {
		team = 0
	}
	switch c.Cmd {
	case "point":
		cue = scorePoint(team, false)
	case "fault":
		if S.Match.IsOver() {
			return
		}
		if fault == 0 {
			fault = 1
			cue = &Cue{Fx: "ding", Clips: []string{"fault"}, Say: map[bool]string{false: "Fault! Servis kedua.", true: "Fault! Second serve."}[en]}
		} else {
			cue = scorePoint(1-S.Match.CurrentServer(), true)
		}
	case "undo":
		if len(S.Undo) == 0 {
			return
		}
		m := S.Undo[len(S.Undo)-1]
		S.Undo = S.Undo[:len(S.Undo)-1]
		cur := S.Match
		m.GoldenPoint, m.StarPoint, m.BestOf, m.SuperTieBreak = cur.GoldenPoint, cur.StarPoint, cur.BestOf, cur.SuperTieBreak
		S.Match = m
		fault = 0
		cue = &Cue{Clips: []string{"koreksi"}}
		ScoreClips(m, cue, named())
		if sc := ScoreSay(m, S.Names, S.Settings.Lang); sc != "" {
			cue.Say = map[bool]string{false: "Koreksi. ", true: "Correction. "}[en] + sc
		}
	case "swap":
		S.Swapped = !S.Swapped
		cue = &Cue{Fx: "ding"}
	case "server":
		S.Match.SetServer(team)
		cue = &Cue{Clips: []string{"servis_untuk", "#N" + strconv.Itoa(team)},
			Say: map[bool]string{false: "Servis untuk ", true: "Serving: "}[en] + S.Names[team]}
	case "reset":
		old := S.Match
		pushUndo()
		m := NewMatch()
		m.GoldenPoint, m.StarPoint, m.BestOf, m.SuperTieBreak = old.GoldenPoint, old.StarPoint, old.BestOf, old.SuperTieBreak
		m.Server = team
		S.Match = m
		fault = 0
		S.TimerBase, S.TimerStart, S.TimerPause = 0, 0, false
		cue = &Cue{Clips: []string{"start", "servis_untuk", "#N" + strconv.Itoa(team)},
			Say: map[bool]string{false: "Ayo mulai! Servis untuk ", true: "Let's play! Serving: "}[en] + S.Names[team]}
	case "timer":
		if S.TimerStart > 0 {
			stopTimer()
			S.TimerPause = true
		} else if !S.Match.IsOver() {
			S.TimerPause = false
			startTimer()
		}
	case "names":
		for i := 0; i < 2 && i < len(c.Names); i++ {
			n := strings.ToUpper(strings.TrimSpace(c.Names[i]))
			if len([]rune(n)) > 24 {
				n = string([]rune(n)[:24])
			}
			if n == "" {
				n = []string{"TIM A", "TIM B"}[i]
			}
			if n != S.Names[i] {
				S.Names[i] = n
				ensureVoice(n)
			}
		}
	case "rename_retry":
		for i := 0; i < 2; i++ {
			delete(recErr, slug(S.Names[i]))
			ensureVoice(S.Names[i])
		}
	case "rules":
		m := S.Match
		if c.Rule == "star" || c.Rule == "golden" || c.Rule == "adv" {
			m.SetRule(c.Rule)
		}
		if c.BestOf == 1 || c.BestOf == 3 || c.BestOf == 5 {
			m.BestOf = c.BestOf
		}
		m.SuperTieBreak = c.SuperTieBreak
		if c.Swapped != nil {
			S.Swapped = *c.Swapped
		}
	case "settings":
		if c.Settings != nil {
			S.Settings = *c.Settings
			if S.Settings.VoiceMode < 0 || S.Settings.VoiceMode > 2 {
				S.Settings.VoiceMode = 0
			}
		}
	case "comment_set":
		if c.K < 0 || c.K > 2 {
			return
		}
		t := strings.TrimSpace(c.Text)
		if len([]rune(t)) > 120 {
			t = string([]rune(t)[:120])
		}
		S.Comments[c.K] = t
		ensureVoice(t)
	case "comment_play":
		if c.K < 0 || c.K > 2 || S.Comments[c.K] == "" {
			return
		}
		t := S.Comments[c.K]
		if voiceURL(t) == "" && spekoKey != "" && !recBusy[slug(t)] {
			delete(recErr, slug(t))
			ensureVoice(t)
		}
		cue = &Cue{Clips: []string{"#C" + strconv.Itoa(c.K)}, Say: t}
	case "quit":
		save()
		select {
		case quitCh <- true:
		default:
		}
		return
	default:
		return
	}
	save()
	broadcast(cue)
}

// ---------- rekam nama / komentar dengan suara pembawa acara (Speko) ----------
const style = "Speak like a very excited, energetic Indonesian sports arena announcer hyping up the crowd. Lively, festive, loud and enthusiastic."

func ensureVoice(text string) {
	s := slug(text)
	if s == "" || spekoKey == "" || voiceURL(text) != "" || recBusy[s] {
		return
	}
	recBusy[s] = true
	delete(recErr, s)
	go func() {
		say := strings.TrimSpace(text)
		if !regexp.MustCompile(`[.!?]$`).MatchString(say) {
			say += "!"
		}
		var errs []string
		ok := false
		for _, url := range []string{"https://api.speko.dev/v1/synthesize", "https://api.speko.ai/v1/synthesize"} {
			for attempt := 0; attempt < 2 && !ok; attempt++ {
				if err := synth(url, say, s, attempt == 0); err != nil {
					errs = append(errs, err.Error())
				} else {
					ok = true
				}
			}
			if ok {
				break
			}
		}
		mu.Lock()
		delete(recBusy, s)
		if !ok {
			e := strings.Join(errs, "; ")
			if len(e) > 160 {
				e = e[:160]
			}
			recErr[s] = e
			fmt.Printf(" Gagal merekam suara %q: %s\n", text, e)
		} else {
			fmt.Printf(" Suara %q siap\n", text)
		}
		broadcast(nil)
		mu.Unlock()
	}()
}

func synth(url, text, s string, withStyle bool) error {
	body := map[string]any{
		"text": text, "intent": map[string]any{"language": "id"}, "voice": "Puck",
		"constraints": map[string]any{"allowedProviders": map[string]any{"tts": []string{"google-tts"}}},
	}
	if withStyle {
		body["instructions"] = style
	}
	jb, _ := json.Marshal(body)
	req, _ := http.NewRequest("POST", url, bytes.NewReader(jb))
	req.Header.Set("Authorization", "Bearer "+spekoKey)
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Accept", "audio/wav, audio/mpeg, audio/*, application/json")
	cl := &http.Client{Timeout: 60 * time.Second}
	res, err := cl.Do(req)
	if err != nil {
		return errors.New("tidak ada internet / server suara tidak terjangkau")
	}
	defer res.Body.Close()
	data, _ := io.ReadAll(res.Body)
	if res.StatusCode >= 400 {
		t := string(data)
		if len(t) > 100 {
			t = t[:100]
		}
		return fmt.Errorf("HTTP %d %s", res.StatusCode, t)
	}
	ct := strings.ToLower(res.Header.Get("Content-Type"))
	if strings.Contains(ct, "json") {
		var j map[string]any
		if json.Unmarshal(data, &j) != nil {
			return errors.New("jawaban tidak dikenal")
		}
		if d, ok := j["data"].(map[string]any); ok {
			j = d
		}
		if a, ok := j["audio_base64"].(string); ok {
			data, err = base64.StdEncoding.DecodeString(a)
			if err != nil {
				return errors.New("audio rusak")
			}
			ct, _ = j["content_type"].(string)
			if ct == "" {
				ct = "audio/wav"
			}
		} else if u, ok := j["url"].(string); ok {
			r2, err := cl.Get(u)
			if err != nil {
				return err
			}
			data, _ = io.ReadAll(r2.Body)
			r2.Body.Close()
			if c2, _ := j["content_type"].(string); c2 != "" {
				ct = c2
			} else {
				ct = r2.Header.Get("Content-Type")
			}
		} else {
			return errors.New("format jawaban tidak dikenal")
		}
		ct = strings.ToLower(ct)
	}
	if len(data) < 200 {
		return errors.New("audio kosong")
	}
	ext := ".wav"
	switch {
	case strings.Contains(ct, "mpeg") || strings.Contains(ct, "mp3") || bytes.HasPrefix(data, []byte("ID3")) || data[0] == 0xFF:
		ext = ".mp3"
	case bytes.HasPrefix(data, []byte("RIFF")):
	default:
		rate := 24000
		if mm := regexp.MustCompile(`rate=(\d+)`).FindStringSubmatch(ct); mm != nil {
			rate, _ = strconv.Atoi(mm[1])
		}
		data = wav(data, rate)
	}
	tmp := filepath.Join(namesDir, s+".tmp")
	if err := os.WriteFile(tmp, data, 0644); err != nil {
		return err
	}
	return os.Rename(tmp, filepath.Join(namesDir, s+ext))
}

func wav(pcm []byte, rate int) []byte {
	h := new(bytes.Buffer)
	le := func(v uint32, n int) {
		for i := 0; i < n; i++ {
			h.WriteByte(byte(v >> (8 * i)))
		}
	}
	h.WriteString("RIFF")
	le(uint32(36+len(pcm)), 4)
	h.WriteString("WAVEfmt ")
	le(16, 4)
	le(1, 2)
	le(1, 2)
	le(uint32(rate), 4)
	le(uint32(rate*2), 4)
	le(2, 2)
	le(16, 2)
	h.WriteString("data")
	le(uint32(len(pcm)), 4)
	h.Write(pcm)
	return h.Bytes()
}

// ---------- HTTP ----------
func events(w http.ResponseWriter, r *http.Request) {
	fl, ok := w.(http.Flusher)
	if !ok {
		http.Error(w, "streaming tidak didukung", 500)
		return
	}
	w.Header().Set("Content-Type", "text/event-stream")
	w.Header().Set("Cache-Control", "no-cache")
	ch := make(chan []byte, 16)
	mu.Lock()
	clients[ch] = true
	b, _ := json.Marshal(Msg{Type: "state", State: view()})
	board := r.URL.Query().Get("board") == "1"
	if board {
		boards++
	}
	mu.Unlock()
	defer func() {
		mu.Lock()
		delete(clients, ch)
		if board {
			boards--
			lastSeen = time.Now()
		}
		mu.Unlock()
	}()
	fmt.Fprintf(w, "data: %s\n\n", b)
	fl.Flush()
	tick := time.NewTicker(20 * time.Second)
	defer tick.Stop()
	for {
		select {
		case m := <-ch:
			fmt.Fprintf(w, "data: %s\n\n", m)
			fl.Flush()
		case <-tick.C:
			fmt.Fprint(w, ": ping\n\n")
			fl.Flush()
		case <-r.Context().Done():
			return
		}
	}
}

var boards int

func poll(w http.ResponseWriter, r *http.Request) {
	since, _ := strconv.ParseInt(r.URL.Query().Get("since"), 10, 64)
	deadline := time.Now().Add(25 * time.Second)
	for {
		mu.Lock()
		if seq != since || time.Now().After(deadline) {
			var b []byte
			if seq != since && lastMsg != nil && since == seq-1 {
				b = lastMsg
			} else {
				b, _ = json.Marshal(Msg{Type: "state", State: view()})
			}
			mu.Unlock()
			w.Header().Set("Content-Type", "application/json")
			w.Header().Set("Cache-Control", "no-store")
			w.Write(b)
			return
		}
		mu.Unlock()
		time.Sleep(150 * time.Millisecond)
	}
}

func lanIPs() []string {
	var out []string
	ifs, _ := net.Interfaces()
	for _, i := range ifs {
		if i.Flags&net.FlagUp == 0 || i.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := i.Addrs()
		for _, a := range addrs {
			if ip, ok := a.(*net.IPNet); ok && ip.IP.To4() != nil && !ip.IP.IsLinkLocalUnicast() {
				out = append(out, ip.IP.String())
			}
		}
	}
	return out
}

func findBrowser() string {
	var c []string
	switch runtime.GOOS {
	case "windows":
		for _, env := range []string{"ProgramFiles", "ProgramFiles(x86)", "LocalAppData"} {
			b := os.Getenv(env)
			if b == "" {
				continue
			}
			c = append(c, filepath.Join(b, `Google\Chrome\Application\chrome.exe`))
		}
		for _, env := range []string{"ProgramFiles(x86)", "ProgramFiles", "LocalAppData"} {
			if b := os.Getenv(env); b != "" {
				c = append(c, filepath.Join(b, `Microsoft\Edge\Application\msedge.exe`))
			}
		}
	case "darwin":
		c = []string{"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"}
	default:
		for _, n := range []string{"google-chrome", "google-chrome-stable", "chromium", "chromium-browser", "microsoft-edge"} {
			if p, err := exec.LookPath(n); err == nil {
				c = append(c, p)
			}
		}
	}
	for _, p := range c {
		if st, err := os.Stat(p); err == nil && !st.IsDir() {
			return p
		}
	}
	return ""
}

func openBoard(url string) bool {
	if os.Getenv("SKORPADEL_NO_BROWSER") != "" {
		return false
	}
	if b := findBrowser(); b != "" {
		prof := filepath.Join(dataDir, "browser")
		cmd := exec.Command(b, "--app="+url, "--start-fullscreen", "--autoplay-policy=no-user-gesture-required",
			"--user-data-dir="+prof, "--no-first-run", "--no-default-browser-check", "--disable-features=Translate",
			"--disable-session-crashed-bubble", "--hide-crash-restore-bubble")
		if cmd.Start() == nil {
			fmt.Println(" Papan skor dibuka di:", b)
			return true
		}
	}
	var cmd *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		cmd = exec.Command("rundll32", "url.dll,FileProtocolHandler", url)
	case "darwin":
		cmd = exec.Command("open", url)
	default:
		cmd = exec.Command("xdg-open", url)
	}
	return cmd.Start() == nil
}

func main() {
	exe, _ := os.Executable()
	base := filepath.Dir(exe)
	if d := os.Getenv("SKORPADEL_DATA"); d != "" {
		dataDir = d
	} else {
		dataDir = filepath.Join(base, "SkorPadel-data")
	}
	if os.MkdirAll(dataDir, 0755) != nil {
		home, _ := os.UserHomeDir()
		dataDir = filepath.Join(home, "SkorPadel-data")
		os.MkdirAll(dataDir, 0755)
	}
	namesDir = filepath.Join(dataDir, "names")
	os.MkdirAll(namesDir, 0755)
	load()

	// cari port yang kosong
	var ln net.Listener
	var err error
	port := 8080
	for ; port < 8100; port++ {
		ln, err = net.Listen("tcp", ":"+strconv.Itoa(port))
		if err == nil {
			break
		}
	}
	if ln == nil {
		fmt.Println("Tidak bisa membuka port:", err)
		time.Sleep(10 * time.Second)
		os.Exit(1)
	}
	local := fmt.Sprintf("http://localhost:%d", port)
	ips := lanIPs()
	remoteURL = local + "/remote"
	if len(ips) > 0 {
		remoteURL = fmt.Sprintf("http://%s:%d/remote", ips[0], port)
	}

	sub, _ := fs.Sub(staticFS, "static")
	files := http.FileServer(http.FS(sub))
	mux := http.NewServeMux()
	mux.HandleFunc("/api/events", events)
	mux.HandleFunc("/api/poll", poll)
	mux.HandleFunc("/api/cmd", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != "POST" {
			http.Error(w, "POST", 405)
			return
		}
		var c Cmd
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<16)).Decode(&c); err != nil {
			http.Error(w, "bad json", 400)
			return
		}
		command(c)
		w.Write([]byte("ok"))
	})
	mux.HandleFunc("/qr.png", func(w http.ResponseWriter, r *http.Request) {
		png, err := qrcode.Encode(remoteURL, qrcode.Medium, 360)
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		w.Header().Set("Content-Type", "image/png")
		w.Write(png)
	})
	mux.HandleFunc("/names/", func(w http.ResponseWriter, r *http.Request) {
		name := filepath.Base(r.URL.Path)
		p := filepath.Join(namesDir, name)
		if st, err := os.Stat(p); err == nil && !st.IsDir() {
			http.ServeFile(w, r, p)
			return
		}
		files.ServeHTTP(w, r)
	})
	mux.HandleFunc("/audio/list.json", func(w http.ResponseWriter, r *http.Request) {
		ents, _ := fs.ReadDir(staticFS, "static/audio")
		var l []string
		for _, e := range ents {
			l = append(l, e.Name())
		}
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(l)
	})
	mux.HandleFunc("/remote", func(w http.ResponseWriter, r *http.Request) {
		r.URL.Path = "/remote.html"
		files.ServeHTTP(w, r)
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if strings.HasSuffix(r.URL.Path, ".html") || r.URL.Path == "/" || strings.HasSuffix(r.URL.Path, ".js") || strings.HasSuffix(r.URL.Path, ".css") {
			w.Header().Set("Cache-Control", "no-cache")
		}
		files.ServeHTTP(w, r)
	})

	fmt.Println("==============================================")
	fmt.Println("   SKOR PADEL v" + version + " - papan skor sudah jalan")
	fmt.Println("==============================================")
	fmt.Println()
	fmt.Println(" Papan skor (laptop / TV via HDMI): ", local)
	fmt.Println(" Remote HP (Wi-Fi yang sama):       ", remoteURL)
	fmt.Println()
	fmt.Println(" Jangan tutup jendela ini selama pertandingan.")
	fmt.Println(" Data skor tersimpan di:", dataDir)

	go func() {
		if err := http.Serve(ln, mux); err != nil {
			fmt.Println(err)
		}
	}()
	for i := 0; i < 2; i++ {
		ensureVoice(S.Names[i])
	}
	for _, c := range S.Comments {
		ensureVoice(c)
	}
	opened := openBoard(local)

	// berhenti sendiri bila papan skor ditutup (tidak ada jendela papan skor > 20 detik)
	go func() {
		start := time.Now()
		for {
			time.Sleep(5 * time.Second)
			mu.Lock()
			b, ls := boards, lastSeen
			mu.Unlock()
			if !opened || b > 0 {
				continue
			}
			if time.Since(start) > 90*time.Second && time.Since(ls) > 20*time.Second && ls.After(start) {
				select {
				case quitCh <- true:
				default:
				}
				return
			}
		}
	}()
	<-quitCh
	mu.Lock()
	save()
	mu.Unlock()
	time.Sleep(400 * time.Millisecond)
	fmt.Println(" Skor Padel ditutup.")
}
