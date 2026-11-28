// The SideStore / AltStore source for the iPhone app (the same fields the GitHub
// workflow wrote): node altstore.mjs <build> <download base> <ipa size>
const [build, base, size] = process.argv.slice(2);
const date = new Date().toISOString().replace(/\.\d+Z$/, 'Z');
const url = `${base}ios/Audiohub-${build}.ipa`;
const version = { version: `1.0.${build}`, buildVersion: build, date, downloadURL: url, size: +size, localizedDescription: `Build ${build}`, minOSVersion: '15.0' };
const app = {
  name: 'Audiohub', bundleIdentifier: 'app.inkwell.books', developerName: 'Audiohub',
  subtitle: 'Audiobooks, podcasts and live text', localizedDescription: 'Audiohub audiobook player.',
  iconURL: `${base}ios/icon-512.png`, tintColor: '#C9A46A',
  versions: [version], version: version.version, versionDate: date, downloadURL: url, size: +size,
  appPermissions: { entitlements: [], privacy: {} },
};
console.log(JSON.stringify({ name: 'Audiohub', identifier: 'app.inkwell.books.source', apps: [app], news: [] }, null, 2));
