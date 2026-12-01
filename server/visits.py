"""One private decision per participant and appointment, using the Korean calendar date."""
import json

DAY_MS = 86_400_000
KST_OFFSET_MS = 9 * 3_600_000


def is_past_appointment(appointment_at, instant):
    return (appointment_at > 0
            and (appointment_at + KST_OFFSET_MS) // DAY_MS < (instant + KST_OFFSET_MS) // DAY_MS)


def due(room, instant):
    return room['status'] == '확정' and is_past_appointment(room['appointmentAtMillis'], instant)

def choices(room):
    by_id = {p['id']: p for p in room['candidates']}
    fields = ('id', 'name', 'address', 'category', 'region', 'latitude', 'longitude', 'providerCategory')
    return [{k: by_id[s['candidateId']].get(k) for k in fields} for s in room['course']]


def select(options, selected):
    from store import require
    require(isinstance(selected,list) and len(selected)<=len(options) and all(isinstance(k,str) for k in selected),
            'Invalid selected visits')
    ids = set(selected)
    require(len(ids)==len(selected) and ids <= {p['id'] for p in options}, 'Unknown visit')
    return [p for p in options if p['id'] in ids]


def agenda(db, user_id, instant):
    history = [json.loads(row['doc']) for row in db.execute(
        'SELECT doc FROM visit_decisions WHERE user_id=? ORDER BY decided_at DESC', (user_id,))]
    processed = {r['roomId'] for r in history}
    pending = []
    for row in db.execute('SELECT r.doc FROM rooms r JOIN members m ON r.id=m.room_id WHERE m.user_id=?', (user_id,)):
        room = json.loads(row['doc'])
        if room['id'] not in processed and due(room, instant):
            pending.append(dict(roomId=room['id'], name=room['name'], version=room['version'],
                                appointmentAtMillis=room['appointmentAtMillis'], places=choices(room)))
    pending.sort(key=lambda r: r['appointmentAtMillis'])
    return dict(pending=pending, history=history)
