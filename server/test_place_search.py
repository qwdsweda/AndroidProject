import io
import json
import os
import threading
import unittest
from http.server import ThreadingHTTPServer
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import urlopen
from place_search import Handler, SearchError, normalize, search_naver


class SearchTests(unittest.TestCase):
    def test_real_coordinate_format_and_markup(self):
        item = dict(title='<b>카페</b> &amp; 성수점', roadAddress='서울 성동구 성수로 1',
                    address='지번 주소', category='음식점&gt;카페', mapx='1270471000', mapy='375447000')
        result = normalize([item, item])
        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]['name'], '카페 & 성수점')
        self.assertEqual(result[0]['category'], '음식점>카페')
        self.assertAlmostEqual(result[0]['longitude'], 127.0471)
        self.assertAlmostEqual(result[0]['latitude'], 37.5447)

    def test_invalid_and_old_coordinates_rejected_address_fallback(self):
        base = dict(title='가게', address='서울 주소', category='', mapx=127.1, mapy=37.5)
        self.assertEqual(normalize([base])[0]['address'], '서울 주소')
        self.assertEqual(normalize([dict(base, mapx='NaN'), dict(base, mapx=311277, mapy=552097),
                                    dict(base, title=''), dict(base, mapx=0, mapy=0)]), [])

    def test_branches_remain_separate(self):
        base = dict(title='동일 상호', address='주소 A', category='', mapx=127.1, mapy=37.5)
        self.assertEqual(len(normalize([base, dict(base, address='주소 B')])), 2)

    def test_upstream_request_contract(self):
        response = io.BytesIO(json.dumps({'items': []}).encode())
        with patch.dict(os.environ, {'NAVER_SEARCH_CLIENT_ID': 'id', 'NAVER_SEARCH_CLIENT_SECRET': 'secret'}), \
                patch('place_search.urlopen', return_value=response) as call:
            self.assertEqual(search_naver('성수 카페'), [])
            request = call.call_args.args[0]
            self.assertTrue(request.full_url.startswith('https://naverapihub.apigw.ntruss.com/search/v1/local?'))
            self.assertIn('display=5', request.full_url)
            self.assertIn('format=json', request.full_url)
            self.assertEqual(request.get_header('X-ncp-apigw-api-key-id'), 'id')
            self.assertIsNone(request.get_header('X-naver-client-secret'))
            self.assertEqual(request.get_header('X-ncp-apigw-api-key'), 'secret')
            self.assertNotIn('secret', request.full_url)

    def test_upstream_failure_is_sanitized(self):
        with patch.dict(os.environ, {'NAVER_SEARCH_CLIENT_ID': 'id', 'NAVER_SEARCH_CLIENT_SECRET': 'secret'}), \
                patch('place_search.urlopen', side_effect=HTTPError('url', 403, 'sensitive body', {}, None)):
            with self.assertRaises(SearchError) as raised:
                search_naver('카페')
            self.assertEqual(raised.exception.status, 503)
            self.assertNotIn('sensitive', raised.exception.message)

    def test_http_routes_validation_and_results(self):
        Handler.calls.clear()
        server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        base = f'http://127.0.0.1:{server.server_port}'
        try:
            with patch('place_search.search_naver', return_value=[]) as search:
                with urlopen(base + '/v1/places/search?query=cafe') as response:
                    self.assertEqual(json.load(response), {'items': []})
                search.assert_called_once_with('cafe')
                with self.assertRaises(HTTPError) as raised:
                    urlopen(base + '/v1/places/search?query=')
                self.assertEqual(raised.exception.code, 400)
            with patch('place_search.search_naver', side_effect=SearchError(429, 'Too many requests')):
                with self.assertRaises(HTTPError) as raised:
                    urlopen(base + '/v1/places/search?query=cafe')
                self.assertEqual(raised.exception.code, 429)
        finally:
            server.shutdown()
            server.server_close()
            worker.join()


if __name__ == '__main__':
    unittest.main()
