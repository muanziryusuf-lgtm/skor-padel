package main

import (
	"fmt"
	"strconv"
	"strings"
)

// Cue = apa yang diputar papan skor: efek, klip pembawa acara, dan teks untuk suara laptop.
type Cue struct {
	Fx    string   `json:"fx,omitempty"`
	Clips []string `json:"clips"`
	Say   string   `json:"say,omitempty"`
}

func (c *Cue) add(s ...string) *Cue { c.Clips = append(c.Clips, s...); return c }

func word(p, lang int) string {
	if lang == 1 {
		return [...]string{"love", "fifteen", "thirty", "forty"}[min(p, 3)]
	}
	return [...]string{"nol", "lima belas", "tiga puluh", "empat puluh"}[min(p, 3)]
}

// ScoreSay = ucapan skor berjalan (suara laptop). Skor tim servis disebut dulu.
func ScoreSay(m *Match, names [2]string, lang int) string {
	en := lang == 1
	if m.IsOver() {
		return ""
	}
	s := m.CurrentServer()
	a, b := m.Points[s], m.Points[1-s]
	if m.TieBreak || m.SuperTb {
		if a == b {
			if en {
				return fmt.Sprintf("%d all", a)
			}
			return fmt.Sprintf("%d sama", a)
		}
		return fmt.Sprintf("%d, %d", a, b)
	}
	if a >= 3 && b >= 3 {
		if a == b {
			if m.IsGoldenPointNow() {
				if en {
					return "Golden point"
				}
				return "Golden point. Poin penentu"
			}
			if m.DeuceNumber() == 2 {
				if en {
					return "Forty-five all. Deuce again"
				}
				return "Empat puluh lima sama. Deuce lagi"
			}
			if en {
				return "Forty all. Deuce"
			}
			return "Empat puluh sama. Deuce"
		}
		lead := 1
		if m.Points[0] > m.Points[1] {
			lead = 0
		}
		return "Advantage, " + names[lead]
	}
	if a == b {
		if en {
			return word(a, lang) + " all"
		}
		return word(a, lang) + " sama"
	}
	return word(a, lang) + ", " + word(b, lang)
}

func SayAfterPoint(before, after *Match, scorer int, names [2]string, lang int) string {
	en := lang == 1
	n := names[scorer]
	if after.IsOver() {
		var parts []string
		for _, h := range after.History {
			if h[4] == 2 {
				parts = append(parts, fmt.Sprintf("%d %d", h[2], h[3]))
			} else {
				parts = append(parts, fmt.Sprintf("%d %d", h[0], h[1]))
			}
		}
		if en {
			return "Game, set and match, " + n + ". " + strings.Join(parts, ", ")
		}
		return "Pertandingan selesai. " + n + " menang. " + strings.Join(parts, ", ")
	}
	if len(after.History) > len(before.History) {
		var t string
		if en {
			t = fmt.Sprintf("Set, %s. Sets %d, %d.", n, after.Sets[0], after.Sets[1])
		} else {
			t = fmt.Sprintf("Set untuk %s. Set %d, %d.", n, after.Sets[0], after.Sets[1])
		}
		if after.SuperTb {
			t += " Super tie-break."
		}
		return t
	}
	if after.Games[0]+after.Games[1] > before.Games[0]+before.Games[1] {
		g0, g1 := after.Games[0], after.Games[1]
		var line string
		if g0 == g1 {
			if en {
				line = fmt.Sprintf("%d all.", g0)
			} else {
				line = fmt.Sprintf("%d sama.", g0)
			}
		} else {
			lead := 1
			if g0 > g1 {
				lead = 0
			}
			v := " unggul "
			if en {
				v = " leads "
			}
			line = fmt.Sprintf("%s%s%d, %d.", names[lead], v, max(g0, g1), min(g0, g1))
		}
		t := "Game untuk " + n + ". " + line
		if en {
			t = "Game, " + n + ". " + line
		}
		if after.TieBreak {
			t += " Tie-break."
		}
		return t
	}
	return ScoreSay(after, names, lang)
}

// ScoreClips = klip skor berjalan (pembawa acara). false jika angka tie-break > 20.
func ScoreClips(m *Match, c *Cue, named [2]bool) bool {
	if m.IsOver() {
		return true
	}
	s := m.CurrentServer()
	a, b := m.Points[s], m.Points[1-s]
	if m.TieBreak || m.SuperTb {
		if a > 20 || b > 20 {
			return false
		}
		if a == 0 && b == 0 {
			return true
		}
		c.add("n_" + strconv.Itoa(a))
		if a == b {
			c.add("sama")
		} else {
			c.add("n_" + strconv.Itoa(b))
		}
		return true
	}
	if a == 0 && b == 0 {
		return true
	}
	if a >= 3 && b >= 3 {
		if a == b {
			d := m.DeuceNumber()
			switch {
			case m.GoldenPoint:
				c.add("golden")
			case m.StarPoint && d >= 3:
				c.add("star50")
			case m.StarPoint && d == 2:
				c.add("deuce2")
			default:
				c.add("deuce40")
			}
		} else {
			lead := 1
			if m.Points[0] > m.Points[1] {
				lead = 0
			}
			if named[lead] {
				c.add("advantage", "#N"+strconv.Itoa(lead))
			} else if a > b {
				c.add("adv_srv")
			} else {
				c.add("adv_rcv")
			}
		}
		return true
	}
	c.add(fmt.Sprintf("p_%d_%d", a, b))
	return true
}

func CueAfterPoint(before, after *Match, scorer int, named [2]bool) *Cue {
	c := &Cue{}
	ns := "#N" + strconv.Itoa(scorer)
	if after.IsOver() {
		c.Fx = "fanfare"
		if named[scorer] {
			return c.add("gsm", ns, "juara")
		}
		return c.add("gsm_juara")
	}
	if len(after.History) > len(before.History) {
		c.Fx = "fanfare"
		if named[scorer] {
			c.add("set_untuk", ns)
		} else {
			c.add("set_plain")
		}
		if after.SuperTb {
			c.add("supertb")
		}
		return c
	}
	if after.Games[0]+after.Games[1] > before.Games[0]+before.Games[1] {
		c.Fx = "cheer"
		if named[scorer] {
			c.add("game_untuk", ns)
		} else {
			c.add("game_plain")
		}
		g0, g1 := after.Games[0], after.Games[1]
		if g0 == g1 {
			if g0 >= 1 && g0 <= 6 {
				c.add("gt_" + strconv.Itoa(g0))
			}
		} else {
			lead := 1
			if g0 > g1 {
				lead = 0
			}
			hi, lo := max(g0, g1), min(g0, g1)
			if hi <= 6 {
				u := fmt.Sprintf("unggul_%d_%d", hi, lo)
				if lead == scorer && named[scorer] {
					c.add(u)
				} else if named[lead] {
					c.add("#N"+strconv.Itoa(lead), u)
				} else {
					c.add("n_"+strconv.Itoa(hi), "n_"+strconv.Itoa(lo))
				}
			}
		}
		if after.TieBreak {
			c.add("tiebreak")
		}
		return c
	}
	c.Fx = "ding"
	if !ScoreClips(after, c, named) {
		c.Clips = nil
	}
	return c
}
