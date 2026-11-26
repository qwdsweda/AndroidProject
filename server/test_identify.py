import unittest
from identify import identify, allowed, instagram_image
from visits import due, DAY_MS, KST_OFFSET_MS

class IdentificationTest(unittest.TestCase):
    SHOP = dict(name='나무집 성수점',category='카페',address='서울특별시 성동구 성수로 15',
                lotAddress='서울특별시 성동구 성수동 17-3',latitude=37.55,longitude=127.03)
    def check(self, text):
        return identify(dict(ocr=text),lambda _: [self.SHOP])['state']

    def test_identity_requires_compatible_address_and_name(self):
        self.assertEqual('matched',self.check('상호: 나무집 성수점\n서울 성동구 성수로\n15'))
        self.assertEqual('matched',self.check('상호: 나무집 성수점\n서울 성동구 성수동 17-3'))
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
