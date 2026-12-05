-- Titles and awarding organisation are stored in composed form (NFC) from 3.4.11 on, so that the duplicate check
-- compares a decomposed copy equal to its original; rows saved earlier are composed here once.
UPDATE awards
   SET title = normalize(title, NFC),
       title_uk = normalize(title_uk, NFC),
       awarding_organization = normalize(awarding_organization, NFC)
 WHERE title IS NOT NFC NORMALIZED
    OR title_uk IS NOT NFC NORMALIZED
    OR awarding_organization IS NOT NFC NORMALIZED;
