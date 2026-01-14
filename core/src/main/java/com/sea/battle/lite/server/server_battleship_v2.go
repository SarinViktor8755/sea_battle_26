// server_battleship_v2.go - Сервер для игры "Морской бой" (matchmaking + friend room + match_found)
// Протокол:
//  - Клиент -> сервер: числовые коды (см. NetCmd.java) или совместимые текстовые команды.
//  - Сервер -> клиент: числовые коды.
//     103|matchId|b64(opponentName)|placeSec   (MATCH_FOUND)
//     104|roomId                              (ROOM_ID)
//     100|time                                (PONG)
//     199|message                             (ERROR)

package main

import (
	"bufio"
	"crypto/rand"
	"encoding/base64"
	"fmt"
	"net"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

type Client struct {
	ID         int
	Conn       net.Conn
	Addr       string
	Name       string
	Token      string
	Version    string
	Connected  time.Time
	LastActive time.Time

	sendCh chan string
	closed chan struct{}
}

type Match struct {
	ID           string
	P1           int
	P2           int
	OpponentName map[int]string
	PlaceSeconds int

	Placed map[int]bool
}

var (
	mu            sync.Mutex
	nextClientID  = 1
	clients       = make(map[int]*Client)
	waitQueue     []int            // client IDs
	friendRooms   = make(map[string]int) // roomId -> host clientID
	matches       = make(map[string]*Match)

	placeSecondsDefault = 45
)

const (
	// Client -> server
	C_FIND_GAME        = 10
	C_CANCEL_FIND      = 11
	C_PLAY_WITH_FRIEND = 12
	C_JOIN_FRIEND      = 13
	C_PLACE_SHIPS      = 14
	C_PING             = 15

	// Server -> client
	S_PONG        = 100
	S_MATCH_FOUND = 103
	S_ROOM_ID     = 104
	S_START_BATTLE= 105
	S_ERROR       = 199
)

// Base64 алфавит используемый в libGDX Base64Coder
const base64Alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
var base64LibGDX = base64.NewEncoding(base64Alphabet)

func main() {
	host := "0.0.0.0"
	port := "442"
	address := fmt.Sprintf("%s:%s", host, port)

	ln, err := net.Listen("tcp", address)
	if err != nil {
		fmt.Printf("❌ Ошибка запуска сервера на %s: %v\n", address, err)
		os.Exit(1)
	}
	defer ln.Close()

	fmt.Printf("🚀 Sea Battle Server v2 запущен на %s\n", address)

	for {
		conn, err := ln.Accept()
		if err != nil {
			fmt.Printf("⚠️ accept error: %v\n", err)
			continue
		}

		mu.Lock()
		id := nextClientID
		nextClientID++
		mu.Unlock()

		go handleClient(conn, id)
	}
}

func handleClient(conn net.Conn, id int) {
	defer conn.Close()

	addr := conn.RemoteAddr().String()
	now := time.Now()

	c := &Client{
		ID:         id,
		Conn:       conn,
		Addr:       addr,
		Connected:  now,
		LastActive: now,
		sendCh:     make(chan string, 32),
		closed:     make(chan struct{}),
	}

	mu.Lock()
	clients[id] = c
	mu.Unlock()

	fmt.Printf("🔗 client #%d connected: %s\n", id, addr)

	// writer goroutine
	go clientWriter(c)

	reader := bufio.NewReader(conn)

	// initial greeting: клиент ожидает хоть что-то
	sendTo(c, fmt.Sprintf("WELCOME|ID:%d\n", id))

	for {
		_ = conn.SetReadDeadline(time.Now().Add(90 * time.Second))
		line, err := reader.ReadString('\n')
		if err != nil {
			fmt.Printf("📴 client #%d disconnected: %v\n", id, err)
			break
		}

		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}

		c.LastActive = time.Now()

		if strings.EqualFold(line, "ping") {
			sendTo(c, fmt.Sprintf("%d|%s\n", S_PONG, time.Now().Format("15:04:05")))
			continue
		}

		// handshake / update name
		if strings.HasPrefix(line, "UPDATE_NAME:") {
			processUpdateName(line, c)
			continue
		}
		if strings.Contains(line, "NAME:") && strings.Contains(line, "TOKEN:") {
			processPlayerInfo(line, c)
			continue
		}

		// numeric command?
		if handled := processNumericCommand(line, c); handled {
			continue
		}

		// legacy string command
		processLegacyCommand(line, c)
	}

	// cleanup
	closeClient(c)
}

func clientWriter(c *Client) {
	for {
		select {
		case msg := <-c.sendCh:
			if msg == "" {
				continue
			}
			_, _ = c.Conn.Write([]byte(msg))
		case <-c.closed:
			return
		}
	}
}

func sendTo(c *Client, msg string) {
	select {
	case c.sendCh <- msg:
	default:
		// если канал переполнен — считаем клиента проблемным
		fmt.Printf("⚠️ send buffer overflow to client #%d\n", c.ID)
	}
}

func closeClient(c *Client) {
	mu.Lock()
	defer mu.Unlock()

	// remove from queue
	waitQueue = removeFromQueue(waitQueue, c.ID)

	// remove from rooms (as host)
	for rid, host := range friendRooms {
		if host == c.ID {
			delete(friendRooms, rid)
		}
	}

	// TODO: match cleanup (по желанию)

	if _, ok := clients[c.ID]; ok {
		delete(clients, c.ID)
	}

	select {
	case <-c.closed:
	default:
		close(c.closed)
	}

	fmt.Printf("✅ client #%d removed. online=%d\n", c.ID, len(clients))
}

func processNumericCommand(line string, c *Client) bool {
	parts := strings.Split(line, "|")
	codeStr := strings.TrimSpace(parts[0])
	code, err := strconv.Atoi(codeStr)
	if err != nil {
		return false
	}

	switch code {
	case C_PING:
		sendTo(c, fmt.Sprintf("%d|%s\n", S_PONG, time.Now().Format("15:04:05")))
		return true

	case C_FIND_GAME:
		handleFindGame(c)
		return true

	case C_CANCEL_FIND:
		handleCancelFind(c)
		return true

	case C_PLAY_WITH_FRIEND:
		handlePlayWithFriend(c)
		return true

	case C_JOIN_FRIEND:
		roomId := ""
		if len(parts) >= 2 {
			roomId = strings.TrimSpace(parts[1])
		}
		handleJoinFriend(c, roomId)
		return true

	case C_PLACE_SHIPS:
		// формат: 14|matchId|data
		matchId := ""
		if len(parts) >= 2 {
			matchId = strings.TrimSpace(parts[1])
		}
		handlePlaceShips(c, matchId)
		return true

	default:
		// неизвестный код — не роняем соединение
		return true
	}
}

func processLegacyCommand(line string, c *Client) {
	cmd := strings.ToLower(strings.TrimSpace(line))

	switch cmd {
	case "find_game", "matchmaking":
		handleFindGame(c)
	case "cancel_find":
		handleCancelFind(c)
	case "playwithfriend":
		handlePlayWithFriend(c)
	default:
		// игнор
	}
}

func handleFindGame(c *Client) {
	mu.Lock()
	defer mu.Unlock()

	if c.Name == "" {
		// имя ещё не пришло, но всё равно можно ставить в очередь
	}

	if contains(waitQueue, c.ID) {
		sendTo(c, "WAITING\n")
		return
	}

	waitQueue = append(waitQueue, c.ID)
	sendTo(c, "WAITING\n")

	tryMakeMatchLocked()
}

func handleCancelFind(c *Client) {
	mu.Lock()
	defer mu.Unlock()

	waitQueue = removeFromQueue(waitQueue, c.ID)
	sendTo(c, "CANCELLED\n")
}

func handlePlayWithFriend(c *Client) {
	mu.Lock()
	defer mu.Unlock()

	// генерируем короткий код комнаты
	rid := newRoomID()
	friendRooms[rid] = c.ID

	sendTo(c, fmt.Sprintf("%d|%s\n", S_ROOM_ID, rid))
}

func handleJoinFriend(c *Client, roomId string) {
	mu.Lock()
	defer mu.Unlock()

	roomId = strings.TrimSpace(roomId)
	if roomId == "" {
		sendTo(c, fmt.Sprintf("%d|%s\n", S_ERROR, "roomId empty"))
		return
	}

	hostID, ok := friendRooms[roomId]
	if !ok {
		sendTo(c, fmt.Sprintf("%d|%s\n", S_ERROR, "room not found"))
		return
	}
	if hostID == c.ID {
		sendTo(c, fmt.Sprintf("%d|%s\n", S_ERROR, "cannot join own room"))
		return
	}

	host, ok1 := clients[hostID]
	joiner, ok2 := clients[c.ID]
	if !ok1 || !ok2 {
		sendTo(c, fmt.Sprintf("%d|%s\n", S_ERROR, "host/joiner offline"))
		return
	}

	// удалить комнату
	delete(friendRooms, roomId)

	// создать матч
	matchId := fmt.Sprintf("M-%d-%d-%d", hostID, joiner.ID, time.Now().UnixNano())
	m := &Match{
		ID: matchId,
		P1: hostID,
		P2: joiner.ID,
		PlaceSeconds: placeSecondsDefault,
		OpponentName: map[int]string{
			hostID:   joiner.Name,
			joiner.ID: host.Name,
		},
		Placed: map[int]bool{},
	}
	matches[matchId] = m

	sendMatchFoundLocked(host, m, hostID)
	sendMatchFoundLocked(joiner, m, joiner.ID)
}

func handlePlaceShips(c *Client, matchId string) {
	mu.Lock()
	defer mu.Unlock()

	m, ok := matches[matchId]
	if !ok {
		// пока не критично — просто игнор
		return
	}
	m.Placed[c.ID] = true

	// когда оба разместили — старт боя (заготовка)
	if m.Placed[m.P1] && m.Placed[m.P2] {
		if p1, ok := clients[m.P1]; ok {
			sendTo(p1, fmt.Sprintf("%d|%s\n", S_START_BATTLE, m.ID))
		}
		if p2, ok := clients[m.P2]; ok {
			sendTo(p2, fmt.Sprintf("%d|%s\n", S_START_BATTLE, m.ID))
		}
	}
}

func tryMakeMatchLocked() {
	// подобрать пару из очереди
	for len(waitQueue) >= 2 {
		p1 := waitQueue[0]
		p2 := waitQueue[1]
		waitQueue = waitQueue[2:]

		c1, ok1 := clients[p1]
		c2, ok2 := clients[p2]
		if !ok1 || !ok2 {
			continue
		}

		matchId := fmt.Sprintf("M-%d-%d-%d", p1, p2, time.Now().UnixNano())
		m := &Match{
			ID: matchId,
			P1: p1,
			P2: p2,
			PlaceSeconds: placeSecondsDefault,
			OpponentName: map[int]string{
				p1: c2.Name,
				p2: c1.Name,
			},
			Placed: map[int]bool{},
		}
		matches[matchId] = m

		sendMatchFoundLocked(c1, m, p1)
		sendMatchFoundLocked(c2, m, p2)
		return
	}
}

func sendMatchFoundLocked(c *Client, m *Match, receiverID int) {
	opp := m.OpponentName[receiverID]
	oppB64 := base64.StdEncoding.EncodeToString([]byte(opp))
	sendTo(c, fmt.Sprintf("%d|%s|%s|%d\n", S_MATCH_FOUND, m.ID, oppB64, m.PlaceSeconds))
}

func processUpdateName(line string, c *Client) {
	// Формат: UPDATE_NAME:encodedName|TOKEN:encodedToken
	payload := strings.TrimPrefix(line, "UPDATE_NAME:")
	parts := strings.Split(payload, "|")

	encodedName := ""
	encodedToken := ""
	for _, p := range parts {
		p = strings.TrimSpace(p)
		if strings.HasPrefix(p, "TOKEN:") {
			encodedToken = strings.TrimPrefix(p, "TOKEN:")
		} else {
			encodedName = p
		}
	}

	name := decodeBase64LibGDX(encodedName)
	token := decodeBase64LibGDX(encodedToken)

	mu.Lock()
	c.Name = name
	c.Token = token
	mu.Unlock()
}

func processPlayerInfo(line string, c *Client) {
	// Формат: NAME:xxx|TOKEN:xxx|VERSION:1.0
	parts := strings.Split(line, "|")
	encodedName := ""
	encodedToken := ""
	version := ""

	for _, part := range parts {
		part = strings.TrimSpace(part)
		if strings.HasPrefix(part, "NAME:") {
			encodedName = strings.TrimPrefix(part, "NAME:")
		} else if strings.HasPrefix(part, "TOKEN:") {
			encodedToken = strings.TrimPrefix(part, "TOKEN:")
		} else if strings.HasPrefix(part, "VERSION:") {
			version = strings.TrimPrefix(part, "VERSION:")
		}
	}

	name := decodeBase64LibGDX(encodedName)
	token := decodeBase64LibGDX(encodedToken)

	mu.Lock()
	c.Name = name
	c.Token = token
	c.Version = version
	mu.Unlock()
}

func decodeBase64LibGDX(encoded string) string {
	if encoded == "" {
		return ""
	}
	decoded, err := base64.StdEncoding.DecodeString(encoded)
	if err == nil {
		return string(decoded)
	}
	decoded, err = base64LibGDX.DecodeString(encoded)
	if err == nil {
		return string(decoded)
	}
	return encoded
}

func newRoomID() string {
	// 6 символов base32-подобных
	const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
	b := make([]byte, 6)
	_, _ = rand.Read(b)
	out := make([]byte, 6)
	for i := 0; i < 6; i++ {
		out[i] = alphabet[int(b[i])%len(alphabet)]
	}
	return string(out)
}

func contains(arr []int, v int) bool {
	for _, x := range arr {
		if x == v {
			return true
		}
	}
	return false
}

func removeFromQueue(arr []int, v int) []int {
	out := arr[:0]
	for _, x := range arr {
		if x != v {
			out = append(out, x)
		}
	}
	return out
}
