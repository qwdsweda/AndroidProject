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
