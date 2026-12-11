package main

import (
	"fmt"
	"strconv"
)

// Match = logika skor padel, sama persis dengan Match.java di aplikasi HP.
type Match struct {
	GoldenPoint   bool     `json:"goldenPoint"`
	StarPoint     bool     `json:"starPoint"`
	BestOf        int      `json:"bestOf"`
	SuperTieBreak bool     `json:"superTieBreak"`
	Points        [2]int   `json:"points"`
	Games         [2]int   `json:"games"`
	Sets          [2]int   `json:"sets"`
	TieBreak      bool     `json:"tieBreak"`
	SuperTb       bool     `json:"superTb"`
	TbStarter     int      `json:"tbStarter"`
	Server        int      `json:"server"`
	Winner        int      `json:"winner"`
	History       [][5]int `json:"history"` // {gamesA, gamesB, tbA, tbB, jenis 0=biasa 1=tiebreak 2=super tb}
}

func NewMatch() *Match { return &Match{StarPoint: true, BestOf: 3, Winner: -1} }

func (m *Match) Copy() *Match {
	c := *m
	c.History = append([][5]int(nil), m.History...)
	return &c
}

func (m *Match) IsOver() bool          { return m.Winner >= 0 }
func (m *Match) SetsToWin() int        { return m.BestOf/2 + 1 }
func (m *Match) CurrentSetNumber() int { return len(m.History) + 1 }

func (m *Match) SetServer(t int) {
	if m.TieBreak || m.SuperTb {
		if m.CurrentServer() != t {
			m.TbStarter = 1 - m.TbStarter
		}
	} else {
		m.Server = t
	}
}

func (m *Match) CurrentServer() int {
	if !(m.TieBreak || m.SuperTb) {
		return m.Server
	}
	n := m.Points[0] + m.Points[1]
	block := (n + 1) / 2
	if block%2 == 0 {
		return m.TbStarter
	}
	return 1 - m.TbStarter
}

func b2i(b bool) int {
	if b {
		return 1
	}
	return 0
}

func (m *Match) AddPoint(w int) {
	if m.IsOver() {
		return
	}
	l := 1 - w
	m.Points[w]++
	if m.TieBreak || m.SuperTb {
		target := 7
		if m.SuperTb {
			target = 10
		}
		if m.Points[w] >= target && m.Points[w]-m.Points[l] >= 2 {
			if m.SuperTb {
				m.History = append(m.History, [5]int{b2i(w == 0), b2i(w == 1), m.Points[0], m.Points[1], 2})
			} else {
				m.Games[w]++
				m.History = append(m.History, [5]int{m.Games[0], m.Games[1], m.Points[0], m.Points[1], 1})
			}
			m.Server = 1 - m.TbStarter
			m.winSet(w)
		}
		return
	}
	decider := m.StarPoint && !m.GoldenPoint && m.Points[l] >= 5 && m.Points[w] == m.Points[l]+1
	if m.Points[w] >= 4 && (m.GoldenPoint || decider || m.Points[w]-m.Points[l] >= 2) {
		m.winGame(w)
	}
}

func (m *Match) winGame(w int) {
	l := 1 - w
	m.Games[w]++
	m.Points = [2]int{}
	m.Server = 1 - m.Server
	if m.Games[w] >= 6 && m.Games[w]-m.Games[l] >= 2 {
		m.History = append(m.History, [5]int{m.Games[0], m.Games[1], 0, 0, 0})
		m.winSet(w)
	} else if m.Games[0] == 6 && m.Games[1] == 6 {
		m.TieBreak = true
		m.TbStarter = m.Server
	}
}

func (m *Match) winSet(w int) {
	m.Sets[w]++
	m.Points = [2]int{}
	m.Games = [2]int{}
	m.TieBreak, m.SuperTb = false, false
	if m.Sets[w] >= m.SetsToWin() {
		m.Winner = w
		return
	}
	need := m.SetsToWin() - 1
	if m.SuperTieBreak && m.BestOf > 1 && m.Sets[0] == need && m.Sets[1] == need {
		m.SuperTb = true
		m.TbStarter = m.Server
	}
}

func (m *Match) star() bool { return m.StarPoint && !m.GoldenPoint }

func (m *Match) deuceLevel(p int) string {
	if !m.star() || p <= 3 {
		return "40"
	}
	if p == 4 {
		return "45"
	}
	return "50"
}

func (m *Match) DeuceNumber() int {
	if m.TieBreak || m.SuperTb {
		return 0
	}
	if m.Points[0] >= 3 && m.Points[0] == m.Points[1] {
		return m.Points[0] - 2
	}
	return 0
}

func (m *Match) IsGoldenPointNow() bool {
	d := m.DeuceNumber()
	if d == 0 {
		return false
	}
	return m.GoldenPoint || (m.star() && d >= 3)
}

func (m *Match) PointText(t int) string {
	if m.TieBreak || m.SuperTb {
		return strconv.Itoa(m.Points[t])
	}
	a, b := m.Points[t], m.Points[1-t]
	if a >= 3 && b >= 3 {
		if a == b {
			return m.deuceLevel(a)
		}
		if a > b {
			return "AD"
		}
		return m.deuceLevel(a)
	}
	return [...]string{"0", "15", "30", "40"}[min(a, 3)]
}

func (m *Match) StatusText() string {
	if m.IsOver() {
		return ""
	}
	if m.SuperTb {
		return "SUPER TIE-BREAK"
	}
	if m.TieBreak {
		return "TIE-BREAK"
	}
	if m.Points[0] >= 3 && m.Points[1] >= 3 {
		if m.Points[0] == m.Points[1] {
			if m.IsGoldenPointNow() {
				return "GOLDEN POINT"
			}
			if d := m.DeuceNumber(); d >= 2 {
				return fmt.Sprintf("DEUCE KE-%d", d)
			}
			return "DEUCE"
		}
		return "ADVANTAGE"
	}
	return ""
}

func SetLabel(h [5]int) string {
	switch h[4] {
	case 2:
		return fmt.Sprintf("[%d-%d]", h[2], h[3])
	case 1:
		return fmt.Sprintf("%d-%d(%d)", h[0], h[1], min(h[2], h[3]))
	}
	return fmt.Sprintf("%d-%d", h[0], h[1])
}

// Rule: "star" (40-45-50), "golden", "adv".
func (m *Match) Rule() string {
	if m.GoldenPoint {
		return "golden"
	}
	if m.StarPoint {
		return "star"
	}
	return "adv"
}

func (m *Match) SetRule(r string) {
	m.GoldenPoint = r == "golden"
	m.StarPoint = r == "star"
}
