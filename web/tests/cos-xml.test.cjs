const { test } = require('node:test');
const assert = require('node:assert/strict');
const cosXml = require('cos-js-sdk-v5/src/cos').util;

test('COS multipart XML is parsed and built without changing part metadata', () => {
  const xml = '<ListPartsResult><Part><PartNumber>1</PartNumber><ETag>&quot;a&quot;</ETag></Part><Part><PartNumber>2</PartNumber><ETag>&quot;b&quot;</ETag></Part></ListPartsResult>';
  assert.deepEqual(cosXml.xml2json(xml), {
    ListPartsResult: { Part: [{ PartNumber: '1', ETag: '"a"' }, { PartNumber: '2', ETag: '"b"' }] },
  });
  assert.equal(cosXml.json2xml({ CompleteMultipartUpload: { Part: [{ PartNumber: 1, ETag: '"a"' }] } }),
    '<CompleteMultipartUpload><Part><PartNumber>1</PartNumber><ETag>&quot;a&quot;</ETag></Part></CompleteMultipartUpload>');
});

test('COS errors and Unicode object keys retain their values', () => {
  assert.deepEqual(cosXml.xml2json('<Error><Code>AccessDenied</Code><Message>A &amp; B</Message></Error>'),
    { Error: { Code: 'AccessDenied', Message: 'A & B' } });
  assert.deepEqual(cosXml.xml2json('<ListBucketResult><Contents><Key>目录/文件.txt</Key><Size>123</Size></Contents></ListBucketResult>'),
    { ListBucketResult: { Contents: { Key: '目录/文件.txt', Size: '123' } } });
});
