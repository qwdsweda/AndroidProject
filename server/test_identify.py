import unittest
from email.message import Message
from io import BytesIO
from unittest.mock import patch
from urllib.error import HTTPError
from identify import identify, allowed, instagram_image, preview, caption_name
from visits import due, DAY_MS, KST_OFFSET_MS

class IdentificationTest(unittest.TestCase):
    SHOP = dict(name='나무집 성수점',category='카페',address='서울특별시 성동구 성수로 15',
                lotAddress='서울특별시 성동구 성수동 17-3',latitude=37.55,longitude=127.03)
    def check(self, text):
        return identify(dict(ocr=text),lambda _: [self.SHOP])['state']

    def test_identity_requires_compatible_address_and_name(self):
        self.assertEqual('matched',self.check('상호: 나무집 성수점\n서울 성동구 성수로\n15'))
        self.assertEqual('matched',self.check('상호: 나무집 성수점\n서울 성동구 성수동 17-3'))
        self.assertEqual('review',self.check('상호: 나무집 성수점\n부산 수영구\n성수로 15'))
        self.assertEqual('review',self.check('상호: 다른 가게\n서울 성동구 성수로 15'))
        self.assertEqual('review',self.check('상호: 나무집 성수점\n부산 수영구 성수로 15'))
        self.assertEqual('review',self.check('상호: 나무집 성수점\n서울 성동구 성수로 150'))
        self.assertEqual('review',self.check('상호: 나무집 성수점'))

    def test_multiple_and_unavailable_preview(self):
        def no_search(q): raise AssertionError(q)
        caption='📍가게 하나\n(서울 중구 무교로 1)\n📍가게 둘\n(서울 중구 무교동 2)'
        data=dict(url='https://www.instagram.com/p/abcdef/')
        result=identify(data,no_search,lambda _:(caption,''))
        self.assertEqual('choose_mention',result['state'])
        self.assertEqual(['가게 하나','가게 둘'],[m['name'] for m in result['mentions']])
        self.assertEqual('needs_input',identify(data,no_search,lambda _:('',''))['state'])
        self.assertEqual('review',identify(dict(data,query='가게 하나'),lambda _:[self.SHOP],no_search)['state'])

    def test_popup_dates_are_removed_before_place_search(self):
        caption = '[잠실 롯데백화점]\n📍더베이베이커리 11.27-12.3\n📍123젤라또 11.3~11.16'
        result = identify({'url': 'https://www.instagram.com/p/DfZVX7jmgyh/'},
                          self.fail, lambda _: (caption, ''))
        self.assertEqual(['더베이베이커리', '123젤라또'], [m['name'] for m in result['mentions']])
        self.assertEqual(caption, result['previewText'])
        for original, expected in [
            ('더베이베이커리 11.27-12.3', '더베이베이커리'),
            ('123젤라또 (11월 3일부터 16일까지)', '123젤라또'),
            ('팝업 기간: 2026-11-27 ~ 2026-12-03 서울숲 카페', '서울숲 카페'),
            ('카페 3.14', '카페 3.14'), ('무교로 12-3', '무교로 12-3'),
        ]:
            with self.subTest(original=original):
                self.assertEqual(expected, caption_name(original))
        searched = []
        def lookup(term):
            searched.append(term)
            return []
        identify({'text': '📍더베이베이커리 11.27-12.3'}, lookup)
        self.assertEqual(['더베이베이커리'], searched)

    def test_caption_shop_heading_precedes_pinned_address(self):
        address = '마포구 성미산로17길 3'
        shop = dict(self.SHOP, name='동명 양과자점', address='서울특별시 ' + address + ' 1층')
        caption = '연남동 디저트 소개\n\n🧡 동명 양과자점\n📍 ' + address
        def lookup(term):
            self.assertEqual('마포구 동명 양과자점', term)
            return [shop]
        for ocr in ('', 'etshop'):
            with self.subTest(ocr=ocr):
                result = identify(dict(url='https://www.instagram.com/p/abcdef/', ocr=ocr),
                                  lookup, lambda _: (caption + '\n' + caption, ''))
                self.assertEqual('matched', result['state'])
                self.assertEqual([shop], result['items'])

        other = '☕ 다른 카페\n📍 마포구 동교로 15'
        multi = identify(dict(text=caption + '\n' + other), self.fail)
        self.assertEqual([dict(name='동명 양과자점', address=address),
                          dict(name='다른 카페', address='마포구 동교로 15')], multi['mentions'])

    def test_account_post_cat_heading(self):
        url = 'https://www.instagram.com/seoulhotple/p/DgEaC5Hj4rP/'
        self.assertEqual('https://www.instagram.com/p/DgEaC5Hj4rP/', allowed(url))
        for route in ('/reel/', '/seoulhotple/reels/'):
            self.assertEqual(allowed(url), allowed('https://instagram.com'+route+'DgEaC5Hj4rP/'))
        self.assertFalse(allowed('https://instagram.com/a/b/p/DgEaC5Hj4rP/'))
        self.assertFalse(allowed('https://seoulhotple.example/p/DgEaC5Hj4rP/'))
        caption = '친구 데려가면 좋아요\n🐱 잠시\n📍 용산구 청파로 330-32'
        shop = dict(self.SHOP, name='잠시', address='서울특별시 용산구 청파로 330-32')
        def search(term):
            self.assertEqual('용산구 잠시', term)
            return [shop]
        result = identify({'url':url}, search, lambda _: (caption,''))
        self.assertEqual(('matched',[shop]), (result['state'],result['items']))

    def test_public_preview_failure_diagnostics(self):
        url = 'https://www.instagram.com/p/AbCdEf/'
        for status, target, reason in [(429, '', 'http_error'), (403, '', 'http_error'),
                                       (302, 'https://www.instagram.com/accounts/login/', 'login_redirect'),
                                       (302, 'https://example.com/', 'unsupported_redirect')]:
            headers = Message()
            if target:
                headers['Location'] = target
            with patch('identify.build_opener') as opener, self.assertLogs('identify', level='WARNING') as logs:
                opener.return_value.open.side_effect = HTTPError(url, status, 'error', headers, BytesIO())
                self.assertEqual(('', ''), preview(url))
            self.assertIn(f'provider=instagram reason={reason} status={status}', logs.output[0])
            self.assertNotIn('AbCdEf', logs.output[0])

    def test_public_links_and_next_day(self):
        self.assertEqual('https://www.instagram.com/p/abcdef/',allowed('https://instagram.com/p/abcdef/?utm_source=a'))
        for u in ('http://localhost','https://instagram.com.evil.example/p/abcdef','https://user@instagram.com/p/abcdef','https://www.instagram.com/accounts/login','https://naver.me:443/a'):
            self.assertFalse(allowed(u))
        self.assertTrue(instagram_image('https://s.test.cdninstagram.com/image.jpg'))
        self.assertFalse(instagram_image('https://cdninstagram.com.example.org/x'))
        midnight=DAY_MS*20000-KST_OFFSET_MS
        room=dict(status='확정',appointmentAtMillis=midnight-1)
        self.assertFalse(due(room,midnight-1))
        self.assertTrue(due(room,midnight))

    def test_repeated_instagram_caption_and_selection(self):
        names = ['다올상점', '마구마구상점', '헤이데이', '두두상점', '수바코']
        caption = '\n'.join(['📍다올상점 (@daole_store)', '📍마구마구상점 @magoo__magoo',
                             '📍헤이데이（@hey_t_hey_）', '📍두두상점 (@doodoo.sangjeom)',
                             '📍수바코 (@_subaco)'])
        metadata = caption + '"\n' + caption + '".'
        result = identify({'url':'https://www.instagram.com/p/DcukxrhCaI6/'},
                          self.fail, lambda _: (metadata, ''))
        self.assertEqual('choose_mention', result['state'])
        self.assertEqual([dict(name=n, address='') for n in names], result['mentions'])
        self.assertEqual(metadata, result['previewText'])
        searched = []
        def search(query):
            searched.append(query)
            return []
        for mention in result['mentions']:
            identify({'query':mention['name']}, search)
        identify({'query':'수바코 (@_subaco)".'}, search)
        self.assertEqual(names + ['수바코'], searched)

    def test_mentions_keep_distinct_addresses_and_branch_names(self):
        caption = ('📍공방 A.B (연남점) (@studio.name)\n📍공방 B\n(서울 중구 무교로 1)\n'
                   '📍공방 B\n(서울 중구 무교로 2)".\n📍공방 B')
        result = identify({'text':caption}, self.fail)
        self.assertEqual([{'name':'공방 A.B (연남점)', 'address':''},
                          {'name':'공방 B', 'address':'서울 중구 무교로 1'},
                          {'name':'공방 B', 'address':'서울 중구 무교로 2'}], result['mentions'])

    def test_decorated_single_shop_still_requires_name_and_address(self):
        text = '📍나무집 성수점 (@tree.shop)".'
        self.assertEqual('review', self.check(text))
        self.assertEqual('matched', self.check(text + '\n서울 성동구 성수로 15'))
        self.assertEqual('matched', self.check('상호: 나무집 성수점 @tree.shop\n서울 성동구 성수로 15'))
        self.assertFalse(identify({'query':'(@only_handle)'}, self.fail)['queries'])

    def test_selected_branch_address_and_region_change_search_and_order(self):
        branches = [dict(self.SHOP, name='공방', address='서울 중구 무교로 1', lotAddress=''),
                    dict(self.SHOP, name='공방', address='서울 중구 무교로 2', lotAddress='')]
        result = identify({'query':'공방','hintAddress':'서울 중구 무교로 2'}, lambda _: branches)
        self.assertEqual(['중구 공방'], result['queries'])
        self.assertEqual([branches[1], branches[0]], result['items'])
        self.assertEqual('review', result['state'])

    def test_caption_region_scopes_selected_shop_with_broad_fallback(self):
        caption = ('연남 합정에서 뭐 하지? on Instagram: "홍대 소품샵 모음\n'
                   '📍헤이데이 (@hey_t_hey_)\n📍수바코 (@_subaco)"')
        result = identify({'url':'https://www.instagram.com/p/abcdef/'}, self.fail, lambda _: (caption,''))
        self.assertEqual(['홍대','홍대'], [m['region'] for m in result['mentions']])
        shop = dict(self.SHOP, name='헤이데이 연남')
        other = dict(self.SHOP, name='홍대헤이데이의원')
        chosen = identify({'query':'헤이데이','hintRegion':'홍대'}, lambda _: [other,shop])
        self.assertEqual(['홍대 헤이데이'], chosen['queries'])
        self.assertEqual([shop,other], chosen['items'])
        self.assertEqual('review', chosen['state'])
        broad = identify({'text':'지역: 성수동\n상호: 나무집 성수점'},
                         lambda q: [] if q.startswith('성수동') else [self.SHOP])
        self.assertEqual(['성수동 나무집 성수점','나무집 성수점'], broad['queries'])
        self.assertEqual('review', broad['state'])
        mixed = identify({'text':'홍대 맛집과 성수 맛집\n📍첫 가게\n📍둘째 가게'}, self.fail)
        self.assertTrue(all('region' not in m for m in mixed['mentions']))

    def test_native_map_share_short_link_and_missing_metadata(self):
        url = 'https://naver.me/5JqrDrVz'
        shop = dict(self.SHOP, name='마구마구상점', address='서울특별시 마포구 동교로 266-11 2층 201호')
        raw = '[네이버지도]\n마구마구상점\n서울 마포구 동교로 266-11 2층 201호\n' + url
        result = identify({'text':raw}, lambda _: [shop], self.fail)
        self.assertEqual('matched', result['state'])
        self.assertEqual(['마포구 마구마구상점'], result['queries'])
        canonical = 'https://m.place.naver.com/place/2006349845/home'
        self.assertEqual(canonical, allowed('https://map.naver.com?pinType=site&pinId=2006349845'))
        self.assertEqual(canonical, allowed('https://map.naver.com/p/entry/place/2006349845?c=15'))
        short = identify({'text':url}, lambda _: [shop], lambda _: ('상호: 마구마구상점',''))
        self.assertEqual('review', short['state'])
        missing = identify({'text':url}, self.fail, lambda _: ('',''))
        self.assertEqual('needs_input', missing['state'])
        self.assertTrue(missing['mapLinkOnly'])
