import unittest
from youtube_source import canonical

class YouTubeTests(unittest.TestCase):
 def test_allowed_links_are_canonicalized(self):
  expected='https://www.youtube.com/watch?v=UF8uR6Z6KLc'
  for link in (expected+'&list=other', 'https://youtu.be/UF8uR6Z6KLc?t=12','https://m.youtube.com/shorts/UF8uR6Z6KLc'):
   self.assertEqual(canonical(link),expected)
 def test_only_youtube_https_single_video(self):
  for link in ('https://127.0.0.1/watch?v=UF8uR6Z6KLc','https://youtube.com.evil.test/watch?v=UF8uR6Z6KLc','https://youtube.com@127.0.0.1/watch?v=UF8uR6Z6KLc','https://youtube.com:443/watch?v=UF8uR6Z6KLc','http://youtu.be/UF8uR6Z6KLc','https://youtube.com/playlist?list=x','https://youtu.be/bad'):
   with self.subTest(link=link),self.assertRaisesRegex(ValueError,'invalid_youtube_url'):canonical(link)

if __name__=='__main__':unittest.main()
