"""Read public share previews and match text/OCR to Naver Local Search candidates."""
import re
from html.parser import HTMLParser
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit, urljoin
from urllib.request import HTTPRedirectHandler, Request, build_opener

from place_search import search_naver
from store import require

URL = re.compile(r'https?://[^\s<>]+')
ROAD = re.compile(r'([가-힣A-Za-z0-9·.]+(?:대로|로|길)(?:\s*\d+번?길)?\s+\d+(?:-\d+)?)(?!\d)')
LOT = re.compile(r'([가-힣0-9]+(?:동|리)\s+(?:산\s*)?\d+(?:-\d+)?)(?!\d)')
LABEL = re.compile(r'^(?:상호(?:명)?|가게(?:명)?|장소(?:명)?|매장(?:명)?|식당명)\s*[:：]\s*(.+)$')
HANDLE = r'@[a-zA-Z0-9_][a-zA-Z0-9_.]*'
ACCOUNT_SUFFIX = re.compile(r'(?:[（(]\s*' + HANDLE + r'\s*[)）]|(?:^|\s)' + HANDLE + r')$')
CAPTION_END = ' \t\r\n"\'“”‘’.,，。!！?？…'
HOSTS = {'naver.me', 'map.naver.com', 'm.place.naver.com', 'pcmap.place.naver.com'}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


class Metadata(HTMLParser):
    def __init__(self):
        super().__init__()
        self.fields = {}

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        key = attrs.get('property') or attrs.get('name')
        if tag == 'meta' and key in ('og:title', 'og:description', 'description', 'og:image'):
            self.fields[key] = (attrs.get('content') or '')[:4000]


def allowed(raw):
    try:
        url = urlsplit(raw)
        if url.scheme != 'https' or url.username or url.password or url.port:
            return ''
        if url.hostname in ('www.instagram.com', 'instagram.com'):
            match = re.fullmatch(r'/p/([A-Za-z0-9_-]{5,32})/?', url.path)
            return 'https://www.instagram.com/p/' + match[1] + '/' if match else ''
        if url.hostname in HOSTS:
            return 'https://' + url.hostname + url.path
    except ValueError:
        pass
    return ''


def preview(raw):
    link = allowed(raw)
    opener = build_opener(NoRedirect)
    for _ in range(4):
        if not link:
            break
        try:
            req = Request(link, headers={'User-Agent':'MoaPlacePreview/1.0', 'Accept':'text/html'})
            with opener.open(req, timeout=4) as response:
                if response.headers.get_content_type() != 'text/html':
                    break
                data = response.read(524288)
            meta = Metadata()
            meta.feed(data.decode('utf-8',errors='replace'))
            values = [meta.fields.get(k, '') for k in ('og:title','og:description','description')]
            caption = '\n'.join(dict.fromkeys(v for v in values if v and v.lower() not in ('instagram','네이버 지도','naver map')))
            image = meta.fields.get('og:image','')
            return caption, image if instagram_image(image) else ''
        except HTTPError as e:
            if e.code not in (301,302,303,307,308):
                break
            link = allowed(urljoin(link,e.headers.get('Location','')))
        except (URLError,OSError,ValueError):
            break
    return '', ''


def instagram_image(raw):
    try:
        url = urlsplit(raw)
        return (url.scheme == 'https' and not url.username and not url.password and url.port is None
                and (url.hostname or '').endswith(('.cdninstagram.com','.fbcdn.net')))
    except ValueError:
        return False


def compact(value):
    return re.sub(r'[\s·,()]', '', value).casefold()


def place_name(value):
    name = value.strip().lstrip('"\'“”‘’').rstrip(CAPTION_END)
    return ACCOUNT_SUFFIX.sub('', name).rstrip(CAPTION_END)


def address_matches(place, evidence, addresses):
    # A repeated road + number in another district is insufficient evidence.
    districts = set(re.findall(r'(?:^|\s)([가-힣]+구)\s', evidence))
    for address in (place['address'], place.get('lotAddress','')):
        found = {compact(m[1]) for pattern in (ROAD,LOT) for m in pattern.finditer(address)}
        if any(compact(a) in found for a in addresses) and all(d in address for d in districts):
            return True
    return False


def identify(data, search=search_naver, get_preview=preview):
    require(isinstance(data,dict), 'Expected JSON')
    parts = []
    for field in ('text','ocr','query','url'):
        value = data.get(field,'')
        require(isinstance(value,str) and len(value) <= (100 if field=='query' else 8000), 'Invalid '+field)
        parts.append(value.strip())
    raw, ocr, query, url = parts
    link = URL.search(raw)
    url = url or (link[0].rstrip(').,]') if link else '')
    hint = data.get('hintAddress','')
    require(isinstance(hint, str) and len(hint) <= 300, 'Invalid hintAddress')
    content = URL.sub('', raw).strip()
    metadata, image = get_preview(url) if url and not query else ('','')
    evidence_info = dict(previewAvailable=bool(metadata), previewText=metadata[:4000], previewImage=image, ocrUsed=bool(ocr))
    evidence = '\n'.join((query,hint)) if query else '\n'.join(filter(None,(content,ocr,metadata)))
    lines = [s.strip(' \t📍#“”"') for s in evidence.splitlines() if s.strip()]
    labeled = [name for s in lines if (m := LABEL.match(s)) and (name := place_name(m[1]))]
    addresses = [m[1] for pattern in (ROAD,LOT) for m in pattern.finditer(evidence)]
    marked = []
    original_lines = evidence.splitlines()
    for i, line in enumerate(original_lines):
        match = re.match(r'^\s*📍\s*(.{1,80})$',line)
        if not match or ROAD.search(match[1]) or LOT.search(match[1]):
            continue
        name = place_name(match[1])
        if not name:
            continue
        address = ''
        for following in original_lines[i+1:i+3]:
            if ROAD.search(following) or LOT.search(following):
                address = following.rstrip(CAPTION_END).strip(' 📍()')[:200]
                break
            if following.lstrip().startswith('📍'):
                break
        item = dict(name=name, address=address)
        if item not in marked:
            marked.append(item)
    names_with_address = {item['name'] for item in marked if item['address']}
    marked = [item for item in marked if item['address'] or item['name'] not in names_with_address]
    if len(marked)>1 and not query:
        return dict(state='choose_mention', mentions=marked[:20], items=[], queries=[],
                    **evidence_info)
    if marked:
        labeled = [m['name'] for m in marked]
    names = labeled or [place_name(s) for s in lines if 2 <= len(s) <= 70 and re.search('[가-힣a-zA-Z]',s)
                        and not re.search(r'^(주소|위치|영업|전화|가격|메뉴|좋아요|댓글)',s)
                        and not ROAD.search(s) and not LOT.search(s)]
    queries = [place_name(query)] if query else names[:2] + addresses[:1]
    queries = list(dict.fromkeys(term for term in queries if term))
    items = {}
    for term in queries[:3]:
        if not term:
            continue
        for item in search(term[:100]):
            items[item['name'],item['address']] = item
    strong = [p for p in items.values() if any(compact(p['name'])==compact(n) for n in names)
              and address_matches(p, evidence, addresses)]
    matched = len(strong)==1 and len(set(map(compact,addresses)))==1 and len(set(map(compact,labeled)))<=1 and not query
    ordered = strong + [p for p in items.values() if p not in strong]
    return dict(state='matched' if matched else 'review' if ordered else 'needs_input',
                items=ordered, queries=queries[:3], addressEvidence=addresses[:3],
                **evidence_info)
