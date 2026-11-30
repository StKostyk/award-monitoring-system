-- Vote values are compared across owners (AC-5.3); store them as NFC with single spaces (AC-7.3, AC-7.4).
update ocr_alias_votes
   set value = btrim(regexp_replace(normalize(value, NFC), '\s+', ' ', 'g'))
 where value <> btrim(regexp_replace(normalize(value, NFC), '\s+', ' ', 'g'));
