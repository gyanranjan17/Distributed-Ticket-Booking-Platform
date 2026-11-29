'use client';

import {type FormEvent, useEffect, useRef, useState} from 'react';
import {ArrowRight, CalendarDays, CheckCircle, Clock, LogOut, MapPin, Menu, Search, Shield, Ticket} from 'lucide-react';

type Session = { userId: number; accessToken: string; expiresIn: number };
type Event = { id: number; name: string; venue: string; totalSeats: number; availableSeats: number };
type Show = { id: number; startTime: string; endTime: string };
type Seat = { id: number; rowLabel: string; seatNumber: string; status: string; price: number };
type Booking = { bookingId: number; showSeatId: number; status: string; amount: number; expiresAt: string };
type Payment = { paymentId: number; status: string };
const base = '';
function uuid() {
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 15) | 64;
    bytes[8] = (bytes[8] & 63) | 128;
    const h = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
    return `${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20)}`;
}
const money = (n: number) => new Intl.NumberFormat('en-IN', {style: 'currency', currency: 'INR'}).format(n);
const date = (s: string) => new Date(s.endsWith('Z') ? s : s + 'Z').toLocaleString('en-IN');
const role = (s: Session | null) => {
    try {
        return JSON.parse(atob(s!.accessToken.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))).role.includes('ADMIN');
    } catch {
        return false;
    }
};

async function request<T>(path: string, method = 'GET', data?: unknown, token?: string, admission?: string): Promise<T> {
    const r = await fetch(base + path, {
        method,
        credentials: 'same-origin',
        headers: {'X-Flashseat-Session': '1', 'Content-Type': 'application/json', ...(token ? {Authorization: `Bearer ${token}`} : {}), ...(admission ? {'X-Admission-Token': admission} : {})},
        body: data === undefined ? undefined : JSON.stringify(data),
        cache: 'no-store'
    });
    const raw = await r.text();
    let body;
    try {
        body = JSON.parse(raw);
    } catch {
        body = null;
    }
    if (!r.ok) throw Object.assign(new Error(body?.message || body?.detail || `Request failed (${r.status})`), {status: r.status});
    return body as T;
}

export default function Home() {
    const [session, setSession] = useState<Session | null>(null);
    const sessionRef = useRef<Session | null>(null);
    const refresh = useRef<Promise<Session> | null>(null);
    const [view, setView] = useState('home');
    const [events, setEvents] = useState<Event[]>([]);
    const [search, setSearch] = useState('');
    const [event, setEvent] = useState<Event | null>(null);
    const [shows, setShows] = useState<Show[]>([]);
    const [show, setShow] = useState<Show | null>(null);
    const [seats, setSeats] = useState<Seat[]>([]);
    const [seat, setSeat] = useState<Seat | null>(null);
    const [queue, setQueue] = useState<{ status: string; position: number } | null>(null);
    const [admission, setAdmission] = useState('');
    const [booking, setBooking] = useState<Booking | null>(null);
    const [payment, setPayment] = useState<Payment | null>(null);
    const [ids, setIds] = useState<number[]>([]);
    const [history, setHistory] = useState<Booking[]>([]);
    const [lookup, setLookup] = useState('');
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');
    const [notice, setNotice] = useState('');
    const [register, setRegister] = useState(false);
    const [now, setNow] = useState(0);
    const [mobile, setMobile] = useState(false);
    const [restoring, setRestoring] = useState(true);
    const [adminEvents, setAdminEvents] = useState<Event[]>([]);
    const [adminShows, setAdminShows] = useState<(Show & {eventId:number; eventName:string})[]>([]);
    const [adminEvent, setAdminEvent] = useState('');
    const [bulk, setBulk] = useState(true);
    async function loadAdmin() {
        setAdminEvents(await api<Event[]>('/api/admin/events'));
        setAdminShows(await api<(Show & {eventId:number; eventName:string})[]>('/api/admin/shows'));
    }
    const restoreStarted = useRef(false);
    useEffect(() => {
        if (restoreStarted.current) return;
        restoreStarted.current = true;
        request<Session>('/api/auth/browser/refresh', 'POST').then(s => {
            save(s);
            setIds(JSON.parse(localStorage.getItem(`flashseat-bookings-${s.userId}`) || '[]'));
        }).catch(e => { if (e.status !== 401) setError(e.message); }).finally(() => setRestoring(false));
    }, []);


    function save(s: Session | null) {
        sessionRef.current = s;
        setSession(s);
    }

    async function api<T>(path: string, method = 'GET', data?: unknown, token?: string): Promise<T> {
        const current = sessionRef.current;
        try {
            return await request<T>(path, method, data, current?.accessToken, token);
        } catch (e) {
            if ((e as { status?: number }).status !== 401 || !current) throw e;
            if (!refresh.current) refresh.current = request<Session>('/api/auth/browser/refresh', 'POST').then(s => {
                if (sessionRef.current?.userId !== current.userId) throw new Error('Session changed');
                save(s);
                return s;
            }).catch(e => {
                if (sessionRef.current?.userId === current.userId) save(null);
                throw e;
            }).finally(() => {
                refresh.current = null;
            });
            const next = await refresh.current;
            return request<T>(path, method, data, next.accessToken, token);
        }
    }

    async function run(fn: () => Promise<void>) {
        setBusy(true);
        setError('');
        setNotice('');
        try {
            await fn();
        } catch (e) {
            setError((e as Error).message);
        } finally {
            setBusy(false);
        }
    }

    function go(v: string) {
        setView(v);
        setError('');
        setNotice('');
        setMobile(false);
    }

    useEffect(() => {
        request<Event[]>('/api/events').then(setEvents).catch(e => setError(e.message));
        const timer = setInterval(() => setNow(Date.now()), 1000);
        return () => clearInterval(timer);
    }, []);
    useEffect(() => {
        if (!show || view !== 'seats') return;
        let active = true;
        const poll = () => request<Seat[]>(`/api/shows/${show.id}/seats`).then(s => {
            if (active) setSeats(s);
        }).catch(() => {
        });
        poll();
        const timer = setInterval(poll, 3000);
        return () => {
            active = false;
            clearInterval(timer);
        };
    }, [show, view]);
    useEffect(() => {
        if (view !== 'queue' || !show || !session || !admission) return;
        let active = true;
        let timer: ReturnType<typeof setTimeout>;
        const poll = async () => {
            try {
                const q = await api<{
                    status: string;
                    position: number
                }>(`/api/shows/${show.id}/waiting-room`, 'POST', {userId: session.userId, token: admission});
                if (!active) return;
                setQueue(q);
                if (q.status === 'ADMITTED') {
                    setView('seats');
                    return;
                }
            } catch (e) {
                if (!active) return;

                setError((e as Error).message);

                if ((e as { status?: number }).status === 403) {
                    setView('event');
                    return;
                }
            }
            if (active) timer = setTimeout(poll, 2500);
        };
        poll();
        return () => {
            active = false;
            clearTimeout(timer);
        }; // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [view, show, session, admission]);
    useEffect(() => {
        if (view !== 'checkout' || !booking || booking.status !== 'PENDING') return;
        let active = true;
        const timer = setInterval(() => api<Booking>(`/api/bookings/${booking.bookingId}`).then(b => {
            if (active) setBooking(b);
        }).catch(() => {
        }), 2000);
        return () => {
            active = false;
            clearInterval(timer);
        }; // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [view, booking?.bookingId, booking?.status]);

    function remember(id: number, userId: number) {
        const key = `flashseat-bookings-${userId}`;
        const list = Array.from(new Set([...JSON.parse(localStorage.getItem(key) || '[]') as number[], id]));
        localStorage.setItem(key, JSON.stringify(list));
        setIds(list);
    }

    async function authenticate(e: FormEvent<HTMLFormElement>) {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        await run(async () => {
            const s = await request<Session>(`/api/auth/browser/${register ? 'register' : 'login'}`, 'POST', {
                email: f.get('email'),
                password: f.get('password')
            });
            save(s);
            setIds(JSON.parse(localStorage.getItem(`flashseat-bookings-${s.userId}`) || '[]'));
            go(event ? 'event' : 'home');
        });
    }

    function openEvent(e: Event) {
        void run(async () => {
            setEvent(e);
            setShow(null);
            setShows(await request<Show[]>(`/api/events/${e.id}/shows`));
            go('event');
        });
    }

  function join(s: Show) {
    setShow(s);
    setSeat(null);
    setSeats([]);
    setQueue(null);

    if (!session) {
      go('login');
      return;
    }

    const key = `flashseat-admission-${session.userId}-${s.id}`;

    let token = sessionStorage.getItem(key);

    if (!token) {
      token = uuid();
      sessionStorage.setItem(key, token);
    }

    setAdmission(token);
    go('queue');
  }

    function reserve() {
        if (!seat || !session) return;
        void run(async () => {
            const b = await api<Booking>('/api/bookings', 'POST', {
                userId: session.userId,
                showSeatId: seat.id
            }, admission);
            remember(b.bookingId, session.userId);
            setBooking(b);
            setPayment(null);
            go('checkout');
        });
    }

    function pay() {
        if (!booking) return;
        void run(async () => {
            const key = `flashseat-payment-${booking.bookingId}`;
            let idempotencyKey = localStorage.getItem(key);
            if (!idempotencyKey) {
                idempotencyKey = uuid();
                localStorage.setItem(key, idempotencyKey);
            }
            const p = await api<Payment>('/api/payments', 'POST', {
                bookingId: booking.bookingId,
                amount: booking.amount,
                idempotencyKey
            });
            setPayment(p);
            const result = await api<Payment>(`/api/payments/${p.paymentId}/process`, 'POST');
            setPayment(result);
            setNotice('Payment processed. Waiting for booking confirmation.');
        });
    }

    function dashboard() {
        if (!session) {
            go('login');
            return;
        }
        go('dashboard');
        void run(async () => {
            const results = await Promise.allSettled(ids.map(id => api<Booking>(`/api/bookings/${id}`)));
            setHistory(results.flatMap(r => r.status === 'fulfilled' ? [r.value] : []));
        });
    }

    function cancel(b: Booking) {
        void run(async () => {
            await api(`/api/bookings/${b.bookingId}/cancel`, 'PATCH');
            const updated = await api<Booking>(`/api/bookings/${b.bookingId}`);
            setBooking(updated);
            setHistory(h => h.map(x => x.bookingId === updated.bookingId ? updated : x));
            setNotice('Booking cancelled.');
        });
    }

    function adminSubmit(e: FormEvent<HTMLFormElement>, kind: string) {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        void run(async () => {
            if (kind === 'event') {
                const x = await api<Event>('/api/events', 'POST', {
                    name: f.get('name'),
                    venue: f.get('venue'),
                    totalSeats: Number(f.get('totalSeats'))
                });
                setEvents(await request<Event[]>('/api/events'));
                await loadAdmin();
                setNotice(`Event created: #${x.id}`);
            } else if (kind === 'show') {
                const x = await api<Show>(`/api/events/${Number(f.get('eventId'))}/shows`, 'POST', {
                    startTime: new Date(String(f.get('start'))).toISOString().slice(0, 19),
                    endTime: new Date(String(f.get('end'))).toISOString().slice(0, 19)
                });
                await loadAdmin();
                setNotice(`Show created: #${x.id}`);
            } else {
                const result = await api<{created:number}>(`/api/admin/shows/${Number(f.get('showId'))}/seats`, 'POST', {
                    rows: bulk ? Number(f.get('rows')) : 1,
                    seatsPerRow: bulk ? Number(f.get('perRow')) : 1,
                    price: Number(f.get('price')),
                    ...(bulk ? {} : {rowLabel: f.get('row'), seatNumber: f.get('number')})
                });
                setNotice(`${result.created} seats assigned.`);
            }
        });
    }

    const seconds = booking?.expiresAt ? Math.max(0, Math.floor((Date.parse(booking.expiresAt.endsWith('Z') ? booking.expiresAt : booking.expiresAt + 'Z') - now) / 1000)) : 0;
    return <div className="shell">
        <header>
            <button className="brand" onClick={() => go('home')}><Ticket/> flash<span>seat.</span></button>
            <button className="mobile" onClick={() => setMobile(!mobile)}><Menu/></button>
            <nav className={mobile ? 'open' : ''}>
                <button onClick={() => go('home')}>Explore</button>
                <button onClick={dashboard}>My tickets</button>
                {role(session) && <button onClick={() => {go('admin'); void run(loadAdmin);}}><Shield size={16}/> Admin</button>}{session ?
                <button onClick={() => {
                    void run(async () => {
                    if (refresh.current) await refresh.current.catch(() => null);
                    await request('/api/auth/browser/logout', 'POST');
                    save(null);
                    setIds([]);
                    setHistory([]);
                    setBooking(null);
                    setPayment(null);
                    go('home');
                    });
                }}><LogOut size={16}/> Sign out</button> :
                <button className="primary" disabled={restoring} onClick={() => go('login')}>{restoring ? 'Restoring session…' : 'Sign in'} <ArrowRight size={16}/></button>}</nav>
        </header>
        <main>
            {error && <div role="alert" className="alert">{error}
                <button onClick={() => setError('')}>×</button>
            </div>}{notice && <div role="status" className="notice">{notice}</div>}
            {view === 'home' && <>
                <section className="hero">
                    <div className="eyebrow">THE LIVE EXPERIENCE STARTS HERE</div>
                    <h1>Be there.<br/><em>Feel everything.</em></h1><p>Discover your next unforgettable night. Reserve
                    your seat with confidence.</p><a className="primary" href="#events">Explore events <ArrowRight
                    size={18}/></a>
                    <div className="hero-art"><Ticket size={180} strokeWidth={0.7}/></div>
                </section>
                <section id="events">
                    <div className="section-head">
                        <div>
                            <div className="eyebrow">DISCOVER</div>
                            <h2>Find your next event</h2></div>
                        <label className="search"><Search size={18}/><input placeholder="Search events or venues"
                                                                            value={search}
                                                                            onChange={e => setSearch(e.target.value)}/></label>
                    </div>
                    <div
                        className="cards">{events.filter(e => (e.name + ' ' + e.venue).toLowerCase().includes(search.toLowerCase())).map((e, i) =>
                        <button className="event-card" key={e.id} onClick={() => openEvent(e)} disabled={busy}>
                            <div className={`poster poster-${i % 3}`}><Ticket
                                size={64}/><span>LIVE / {String(e.id).padStart(2, '0')}</span></div>
                            <div className="card-body"><h3>{e.name}</h3><p><MapPin size={15}/> {e.venue}</p>
                                <div className="between"><small>{e.totalSeats} venue seats</small><ArrowRight
                                    size={19}/></div>
                            </div>
                        </button>)}</div>
                    {!events.length && <p>No events available yet.</p>}</section>
            </>}
            {view === 'login' && <section className="panel narrow">
                <div className="eyebrow">YOUR ACCESS PASS</div>
                <h2>{register ? 'Create an account' : 'Welcome back'}</h2>
                <form onSubmit={authenticate}><label>Email<input name="email" type="email" required
                                                                 autoComplete="email"/></label><label>Password<input
                    name="password" type="password" minLength={8} maxLength={72} required
                    autoComplete={register ? 'new-password' : 'current-password'}/></label>
                    <button className="primary" disabled={busy}>{register ? 'Register' : 'Sign in'}</button>
                </form>
                <button
                    onClick={() => setRegister(!register)}>{register ? 'Already registered? Sign in' : 'New here? Create an account'}</button>
            </section>}
            {view === 'event' && event && <section>
                <button onClick={() => go('home')}>← All events</button>
                <div className="panel">
                    <div className="eyebrow">LIVE EVENT</div>
                    <h1>{event.name}</h1><p><MapPin size={17}/> {event.venue}</p></div>
                <h2>Choose a show</h2>
                <div className="cards">{shows.map(s => <button className="panel show" key={s.id}
                                                               onClick={() => join(s)}><CalendarDays/>
                    <h3>{date(s.startTime)}</h3><p>Ends {date(s.endTime)}</p><span
                        className="primary">Select show <ArrowRight size={16}/></span></button>)}</div>
                {!shows.length && <p>No shows scheduled.</p>}</section>}
            {view === 'queue' && <section className="panel narrow center"><Clock size={48}/>
                <div className="eyebrow">VIRTUAL WAITING ROOM</div>
                <h2>{queue?.status === 'WAITING' ? `You're #${queue.position} in line` : 'Checking admission…'}</h2>
                <p>Keep this page open. We will automatically admit you when space is available.</p>
                <div className="pulse"/>
                <button onClick={() => go('event')}>Leave queue</button>
            </section>}
            {view === 'seats' && <section>
                <button onClick={() => go('event')}>← Shows</button>
                <h2>Choose your seat</h2><p>{event?.name} · {show && date(show.startTime)}</p>
                <div className="seat-layout">
                    <div className="panel">
                        <div className="stage">STAGE</div>
                        <div className="legend">Available · Selected · Locked / booked</div>
                        {Array.from(new Set(seats.map(s => s.rowLabel))).map(row => <div className="seat-row" key={row}>
                            <small>{row}</small>{seats.filter(s => s.rowLabel === row).map(s => <button key={s.id}
                                                                                                        title={`${row}${s.seatNumber} · ${money(s.price)} · ${s.status}`}
                                                                                                        disabled={s.status !== 'AVAILABLE'}
                                                                                                        className={`seat ${seat?.id === s.id ? 'selected' : ''}`}
                                                                                                        onClick={() => setSeat(s)}>{s.seatNumber}</button>)}
                        </div>)}{!seats.length && <p>No seats configured.</p>}</div>
                    <aside className="panel"><h3>Your selection</h3>
                        <p>{seat ? `${seat.rowLabel}${seat.seatNumber}` : 'Select an available seat'}</p>
                        <h2>{seat ? money(seat.price) : '—'}</h2>
                        <button className="primary"
                                disabled={busy || !seat || seats.find(s => s.id === seat.id)?.status !== 'AVAILABLE'}
                                onClick={reserve}>Reserve seat
                        </button>
                        <p className="muted">One seat per booking.</p></aside>
                </div>
            </section>}
            {view === 'checkout' && booking && <section className="panel narrow">
                <div className="eyebrow">BOOKING #{booking.bookingId}</div>
                <h2>{booking.status === 'CONFIRMED' ? 'You’re going!' : 'Your reservation'}</h2>{booking.status === 'CONFIRMED' &&
                <CheckCircle size={48}/>}<p>Status: <strong>{booking.status}</strong></p>
                <h1>{money(booking.amount)}</h1>{booking.status === 'PENDING' && <><p>Time
                remaining: {Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, '0')}</p>
                <button className="primary" onClick={pay}
                        disabled={busy || !seconds || payment?.status === 'SUCCESS'}>Pay with simulated gateway
                </button>
                <button disabled={busy || payment?.status === 'SUCCESS'} onClick={() => cancel(booking)}>Cancel
                    reservation
                </button>
            </>}{payment && <p>Payment #{payment.paymentId}: {payment.status}</p>}
                <button onClick={dashboard}>My tickets</button>
            </section>}
            {view === 'dashboard' &&
                <section><h2>My tickets</h2><p>Bookings saved on this browser. You can also retrieve a booking by
                    ID.</p>
                    <form className="inline" onSubmit={e => {
                        e.preventDefault();
                        void run(async () => {
                            const b = await api<Booking>(`/api/bookings/${Number(lookup)}`);
                            remember(b.bookingId, session!.userId);
                            setHistory(h => [...h.filter(x => x.bookingId !== b.bookingId), b]);
                        });
                    }}><input type="number" min="1" required placeholder="Booking ID" value={lookup}
                              onChange={e => setLookup(e.target.value)}/>
                        <button className="primary" disabled={busy}>Find booking</button>
                    </form>
                    <div className="cards">{history.map(b => <article className="panel" key={b.bookingId}><Ticket/>
                        <h3>Booking #{b.bookingId}</h3><p>{b.status} · {money(b.amount)}</p>
                        <button onClick={() => {
                            setBooking(b);
                            setPayment(null);
                            go('checkout');
                        }}>View booking
                        </button>
                        {b.status === 'PENDING' && <button disabled={busy} onClick={() => cancel(b)}>Cancel</button>}
                    </article>)}</div>
                </section>}
            {view === 'admin' && role(session) && <section>
                <div className="eyebrow">OPERATIONS</div>
                <h2>Admin dashboard</h2>
                <div className="cards">
                    <form className="panel" onSubmit={e => adminSubmit(e, 'event')}><h3>Create event</h3>
                        <label>Name<input name="name" required/></label><label>Venue<input name="venue"
                                                                                           required/></label><label>Total
                            seats<input name="totalSeats" type="number" min="1" required/></label>
                        <button className="primary" disabled={busy}>Create event</button>
                    </form>
                    <form className="panel" onSubmit={e => adminSubmit(e, 'show')}><h3>Create show</h3>
                        <label>Event<select name="eventId" required>{adminEvents.map(e => <option key={e.id}
                                                                                             value={e.id}>{e.name} (#{e.id})</option>)}</select></label><label>Starts<input
                            type="datetime-local" name="start" required/></label><label>Ends<input type="datetime-local"
                                                                                                   name="end" required/></label>
                        <button className="primary" disabled={busy}>Create show</button>
                    </form>
                    <form className="panel" onSubmit={e => adminSubmit(e, 'seat')}><h3>Create and assign seat</h3>
                        <label>Event<select value={adminEvent} onChange={e => setAdminEvent(e.target.value)} required><option value="">Select event</option>{adminEvents.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}</select></label>
                        <label>Show<select key={adminEvent} name="showId" required><option value="">Select show</option>{adminShows.filter(s => String(s.eventId) === adminEvent).map(s => <option key={s.id} value={s.id}>{date(s.startTime)}</option>)}</select></label>
                        <label>Mode<select value={bulk ? 'bulk' : 'single'} onChange={e => setBulk(e.target.value === 'bulk')}><option value="bulk">Bulk generation</option><option value="single">Single seat</option></select></label>
                        {bulk ? <><label>Rows<input name="rows" type="number" min="1" max="100" defaultValue="10" required/></label><label>Seats per row<input name="perRow" type="number" min="1" max="100" defaultValue="20" required/></label></> : <><label>Row<input name="row" required/></label><label>Seat number<input name="number" required/></label></>}
                        <label>Price<input name="price" type="number" min="0.01" step="0.01" required/></label>
                        <button className="primary" disabled={busy || !adminEvent}>{bulk ? 'Generate and assign seats' : 'Assign seat'}</button>
                    </form>
                </div>
            </section>}
        </main>
        <footer>FLASHSEAT / Built for the live experience <span>Secure booking · Local demo</span></footer>
    </div>;
}
