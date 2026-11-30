"""Read public share previews and match text/OCR to Naver Local Search candidates."""
import logging
import re
from html.parser import HTMLParser
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlsplit, urljoin
from urllib.request import HTTPRedirectHandler, Request, build_opener

from place_search import search_naver
from store import require

URL = re.compile(r'https?://[^\s<>]+')
ROAD = re.compile(r'([가-힣A-Za-z0-9·.]+(?:대로|로|길)(?:\s*\d+번?길)?\s+\d+(?:-\d+)?)(?!\d)')
LOT = re.compile(r'([가-힣0-9]+(?:동|리)\s+(?:산\s*)?\d+(?:-\d+)?)(?!\d)')
LABEL = re.compile(r'^(?:상호(?:명)?|가게(?:명)?|장소(?:명)?|매장(?:명)?|식당명)\s*[:：]\s*(.+)$')
# A shop heading in a caption footer, immediately followed by a pinned street address.
SHOP_HEADING = re.compile(r'^\s*[🧡💛💚💙💜🤎🖤🤍🩷🩵🩶♥❤🏠🏪☕🍽🐱🐈🐾]️?\s*(.{1,60})$')
HANDLE = r'@[a-zA-Z0-9_][a-zA-Z0-9_.]*'
ACCOUNT_SUFFIX = re.compile(r'(?:[（(]\s*' + HANDLE + r'\s*[)）]|(?:^|\s)' + HANDLE + r')$')
CAPTION_END = ' \t\r\n"\'“”‘’.,，。!！?？…'
HOSTS = {'naver.me', 'map.naver.com', 'm.place.naver.com', 'pcmap.place.naver.com'}
MAP_HEADER = re.compile(r'^\s*\[네이버\s*지도\]\s*', re.I)
PLACE_PATH = re.compile(r'/(?:entry/place|place|restaurant|cafe|hospital|hairshop|nailshop|accommodation)/([0-9]{1,20})(?:/|$)')
# Common neighbourhood names used without an administrative suffix in captions.
NEIGHBOURHOODS = {'홍대', '연남', '합정', '망원', '성수', '잠실', '건대', '신촌', '서면', '해운대', '광안리'}
NEIGHBOURHOOD = re.compile(r'(?<![가-힣])(' + '|'.join(sorted(NEIGHBOURHOODS)) +
                           r')(?=에서|의\s|맛집|카페|소품샵|\s|[#·,/]|$)')
AREA = r'[가-힣]{1,10}(?:특별자치시|광역시|특별시|시|군|구|읍|면|동)'
LOCAL_AREA = re.compile(r'(?<![가-힣])(' + AREA + r')(?=에서|\s+(?:맛집|카페|소품샵|여행|투어))')
AREA_LABEL = re.compile(r'^\s*(?:지역|동네)\s*[:：]\s*([가-힣0-9 ]{1,40})\s*$')
CAPTION_PREFIX = re.compile(r'(?im)^.*?(?:on Instagram:|on [A-Za-z]+ \d+, \d{4}:)\s*["“]?')

MONTH = r'(?:0?[1-9]|1[0-2])'
DAY = r'(?:0?[1-9]|[12][0-9]|3[01])'
MONTH_DAY = rf'{MONTH}\s*[./-]\s*{DAY}'
KOREAN_DATE = rf'{MONTH}\s*월\s*{DAY}\s*일'
FULL_DATE = rf'(?:19|20)[0-9]{{2}}\s*(?:[./-]\s*{MONTH_DAY}|년\s*{KOREAN_DATE})'
DATE = rf'(?:{FULL_DATE}|{KOREAN_DATE}|{MONTH_DAY})(?:\s*\([월화수목금토일](?:요일)?\))?'
DATE_LABEL = r'(?:행사\s*기간|운영\s*기간|팝업\s*기간|기간|일정)\s*[:：]?\s*'
SCHEDULE = (rf'(?:(?:{DATE_LABEL})?{DATE}\s*(?:부터|[-~～〜–—])\s*(?:{DATE}|{DAY}\s*일)(?:\s*까지)?'
            rf'|{DATE_LABEL}{DATE}|{DATE}\s*까지|{FULL_DATE}|{KOREAN_DATE})')
CAPTION_SCHEDULE = re.compile(rf'(?:^|\s+|(?=[(（\[]))[(（\[]?\s*{SCHEDULE}(?:\s*[)）\]])?(?=\s|$)')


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
            # 계정 이름이 낀 링크(/seoulhotple/p/ID/)와 릴스(/reel/ID/)도 /p/ID/ 로 정리
            match = re.fullmatch(r'(?:/[A-Za-z0-9._]{1,30})?/(?:p|reel|reels)/([A-Za-z0-9_-]{5,32})/?', url.path)
            return 'https://www.instagram.com/p/' + match[1] + '/' if match else ''
        if url.hostname in HOSTS:
            if url.hostname == 'map.naver.com':
                params = parse_qs(url.query)
                match = PLACE_PATH.search(url.path)
                place_id = match[1] if match else ''
                if not place_id and params.get('pinType') == ['site']:
                    candidate = params.get('pinId', [''])[0]
                    if re.fullmatch('[0-9]{1,20}', candidate):
                        place_id = candidate
                if place_id:
                    return 'https://m.place.naver.com/place/' + place_id + '/home'
            return 'https://' + url.hostname + url.path
    except ValueError:
        pass
    return ''


def preview(raw):
    try:
        host = urlsplit(raw).hostname
    except ValueError:
        host = None
    provider = 'instagram' if host in ('instagram.com', 'www.instagram.com') else 'naver' if host in HOSTS else 'other'

    def unavailable(reason, status=None):
        logging.getLogger(__name__).warning('place_preview provider=%s reason=%s status=%s', provider, reason, status)
        return '', ''

    link = allowed(raw)
    if not link:
        return unavailable('unsupported_url')
    opener = build_opener(NoRedirect)
    for _ in range(4):
        try:
            req = Request(link, headers={'User-Agent':'MoaPlacePreview/1.0', 'Accept':'text/html'})
            with opener.open(req, timeout=4) as response:
                if response.headers.get_content_type() != 'text/html':
                    return unavailable('non_html', response.status)
                data = response.read(524288)
            meta = Metadata()
            meta.feed(data.decode('utf-8',errors='replace'))
            if urlsplit(link).hostname in HOSTS:
                name = re.sub(r'\s*[:|\-·]\s*네이버(?:\s*(?:지도|플레이스))?\s*$', '',
                              meta.fields.get('og:title', '')).strip()
                if not name or name.replace(' ', '').casefold() in ('네이버', '네이버지도', '네이버플레이스', 'navermap'):
                    return unavailable('no_place_metadata', response.status)
                description = meta.fields.get('og:description', '')
                address = next((s for s in description.splitlines() if ROAD.search(s) or LOT.search(s)), '')
                return ('상호: ' + name + '\n' + address).strip(), ''
            values = [meta.fields.get(k, '') for k in ('og:title','og:description','description')]
            if any(v.strip().casefold() in ('login • instagram', 'login • instagram photos and videos',
                                               'instagram에 로그인', '로그인 • instagram') for v in values):
                return unavailable('login_required', response.status)
            caption = '\n'.join(dict.fromkeys(v for v in values if v and v.lower() not in ('instagram','네이버 지도','naver map')))
            image = meta.fields.get('og:image','')
            image = image if instagram_image(image) else ''
            if not caption and not image:
                return unavailable('no_post_metadata', response.status)
            return caption, image
        except HTTPError as e:
            with e:
                if e.code not in (301,302,303,307,308):
                    return unavailable('http_error', e.code)
                target = urljoin(link, e.headers.get('Location', ''))
                try:
                    dest = urlsplit(target)
                    login = (provider == 'instagram' and dest.hostname in ('www.instagram.com', 'instagram.com')
                             and dest.path.rstrip('/') == '/accounts/login')
                    if login or (provider == 'naver' and dest.hostname == 'nid.naver.com'):
                        return unavailable('login_redirect', e.code)
                except ValueError:
                    return unavailable('invalid_redirect', e.code)
                link = allowed(target)
                if not link:
                    return unavailable('unsupported_redirect', e.code)
        except (URLError,OSError,ValueError):
            return unavailable('network_error')
    return unavailable('too_many_redirects')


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


def caption_name(raw):
    # A bare decimal or street number may be part of the business name.
    name = CAPTION_SCHEDULE.sub(' ', place_name(raw))
    return place_name(' '.join(name.split()))


def region_hint(text):
    # Read the caption itself, not the publisher's profile name or another shop's address.
    areas = set()
    for line in text.splitlines():
        if line.lstrip().startswith('📍') or LABEL.match(line) or ROAD.search(line) or LOT.search(line):
            continue
        label = AREA_LABEL.match(line)
        if label:
            areas.add(label[1].strip())
        else:
            areas.update(NEIGHBOURHOOD.findall(line))
            areas.update(LOCAL_AREA.findall(line))
    return areas.pop() if len(areas) == 1 else ''


def address_area(address):
    words = address.split()
    districts = [w for w in words if re.fullmatch(r'[가-힣]{1,10}[구군]', w)]
    return next(iter(districts), next((w for w in words if re.fullmatch(AREA, w)), ''))


def name_rank(name, candidate):
    if compact(candidate) == compact(name):
        return 0
    if re.match(re.escape(name.strip()) + r'(?:\s|[（(])', candidate, re.I):
        return 1
    return 2


def address_context(evidence):
    # Qualify a road or lot number using its address line. Caption words like 친구 are not districts.
    lines = []
    for pattern in (ROAD, LOT):
        for match in pattern.finditer(evidence):
            start = evidence.rfind('\n', 0, match.start()) + 1
            if start:
                previous = evidence.rfind('\n', 0, start - 1) + 1
                prefix = evidence[previous:start].strip(' 📍()\t\r\n')
                if re.fullmatch(r'(?:서울|부산|대구|인천|광주|대전|울산|세종|' + AREA + r')(?:\s+' + AREA + r')*', prefix):
                    start = previous
            lines.append(evidence[start:match.end()])
    return '\n'.join(lines)


def address_matches(place, evidence, addresses):
    # A repeated road + number in another district is insufficient evidence.
    districts = set(re.findall(r'(?:^|\s)([가-힣]+구)\s', evidence))
    cities = re.findall(r'(?m)^\s*[📍(]?\s*(?:주소\s*[:：]\s*)?(서울|부산|대구|인천|광주|대전|울산|세종)'
                        r'(?:특별자치시|광역시|특별시|시)?\s', evidence)
    for address in (place['address'], place.get('lotAddress','')):
        found = {compact(m[1]) for pattern in (ROAD,LOT) for m in pattern.finditer(address)}
        if (any(compact(a) in found for a in addresses) and all(d in address.split() for d in districts)
                and all(address.startswith(c) for c in cities)):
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
    selected_region = data.get('hintRegion', '')
    require(isinstance(selected_region, str) and len(selected_region) <= 60, 'Invalid hintRegion')
    content = URL.sub('', raw).strip()
    map_lines = MAP_HEADER.sub('', content).strip().splitlines() if MAP_HEADER.match(content) else []
    map_has_name = bool(map_lines and not ROAD.search(map_lines[0]) and not LOT.search(map_lines[0]))
    if map_has_name:
        map_lines[0] = '상호: ' + map_lines[0]
        content = '\n'.join(map_lines)
    metadata, image = get_preview(url) if url and not query and not map_has_name else ('','')
    evidence_info = dict(previewAvailable=bool(metadata), previewText=metadata[:4000], previewImage=image, ocrUsed=bool(ocr))
    if not content and not query and not ocr and urlsplit(allowed(url)).hostname in HOSTS:
        evidence_info['mapLinkOnly'] = True
    evidence = '\n'.join((query,hint)) if query else '\n'.join(filter(None,(content,ocr,CAPTION_PREFIX.sub('',metadata))))
    if not query:
        # A shop ending in 리 followed by a date can otherwise look like a lot address.
        evidence = '\n'.join(CAPTION_SCHEDULE.sub(' ', line).strip() for line in evidence.splitlines())
    lines = [s.strip(' \t📍#“”"') for s in evidence.splitlines() if s.strip()]
    labeled = [name for s in lines if (m := LABEL.match(s)) and (name := caption_name(m[1]))]
    addresses = [m[1] for pattern in (ROAD,LOT) for m in pattern.finditer(evidence)]
    address_text = address_context(evidence) if addresses else ''
    marked = []
    original_lines = evidence.splitlines()
    for i, line in enumerate(original_lines):
        match = re.match(r'^\s*📍\s*(.{1,80})$',line)
        if not match:
            continue
        entry = caption_name(match[1])
        if ROAD.search(entry) or LOT.search(entry):
            heading = SHOP_HEADING.fullmatch(original_lines[i-1].strip()) if i else None
            if not heading or ROAD.search(heading[1]) or LOT.search(heading[1]):
                continue
            name = caption_name(heading[1])
            address = match[1].rstrip(CAPTION_END).strip(' ()')
        else:
            name = entry
            address = ''
            for following in original_lines[i+1:i+3]:
                if ROAD.search(following) or LOT.search(following):
                    address = following.rstrip(CAPTION_END).strip(' 📍()')[:200]
                    break
                if following.lstrip().startswith('📍'):
                    break
        if not name:
            continue
        item = dict(name=name, address=address)
        if item not in marked:
            marked.append(item)
    names_with_address = {item['name'] for item in marked if item['address']}
    marked = [item for item in marked if item['address'] or item['name'] not in names_with_address]
    if len(marked)>1 and not query:
        area = region_hint(evidence)
        for mention in marked:
            if area and not mention['address']:
                mention['region'] = area
        return dict(state='choose_mention', mentions=marked[:20], items=[], queries=[],
                    **evidence_info)
    if marked:
        labeled = [m['name'] for m in marked]
    names = labeled or [n for s in lines if 2 <= len(s) <= 70 and re.search('[가-힣a-zA-Z]',s)
                        and not re.search(r'^(주소|위치|영업|전화|가격|메뉴|좋아요|댓글)',s)
                        and not MAP_HEADER.match(s) and not AREA_LABEL.match(s)
                        and not ROAD.search(s) and not LOT.search(s) and (n := caption_name(s))]
    primary = place_name(query) if query else next(iter(names), '')
    address = hint if query else next((s for s in lines if ROAD.search(s) or LOT.search(s)), '')
    area = address_area(address) or (selected_region.strip() if query else region_hint(evidence))
    queries = []
    items = {}
    def lookup(term):
        term = term[:100].strip()
        if term and term not in queries and len(queries) < 3:
            queries.append(term)
            for item in search(term):
                items[item['name'], item['address']] = item

    if primary and area and area not in primary:
        lookup(area + ' ' + primary)
    if not any(name_rank(primary, item['name']) < 2 for item in items.values()):
        lookup(primary)
    if not query and not labeled and len(names) > 1:
        lookup(names[1])
    if addresses and not any(name_rank(primary, item['name']) < 2 and address_matches(item, address_text, addresses)
                             for item in items.values()):
        lookup(addresses[0])
    strong = [p for p in items.values() if any(compact(p['name'])==compact(n) for n in names)
              and address_matches(p, address_text, addresses)]
    matched = len(strong)==1 and len(set(map(compact,addresses)))==1 and len(set(map(compact,labeled)))<=1 and not query
    ordered = strong + sorted((p for p in items.values() if p not in strong),
                              key=lambda p: (not (addresses and address_matches(p, address_text, addresses)
                                                  and name_rank(primary, p['name']) < 2),
                                             name_rank(primary, p['name'])))
    return dict(state='matched' if matched else 'review' if ordered else 'needs_input',
                items=ordered, queries=queries[:3], addressEvidence=addresses[:3],
                **evidence_info)
