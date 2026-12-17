"""Check the release selection and emit deterministic SHA-256 sums from the reactor root."""
from hashlib import sha256
from pathlib import Path
import xml.etree.ElementTree as ET
from zipfile import ZipFile

version = '0.1.0-alpha'
group = 'io.github.ep1401.eventguard'
for name in ('parent', 'core', 'hook', 'junit', 'spring'):
    module = 'eventguard-' + name
    root = Path('.') if name == 'parent' else Path(module)
    pom = root / 'pom.xml'
    model = ET.parse(pom)
    owner = model.getroot() if name == 'parent' else model.find('{*}parent')
    if (model.findtext('{*}artifactId') != module or owner.findtext('{*}groupId') != group
            or owner.findtext('{*}version') != version):
        raise SystemExit(f'Unexpected coordinates in {pom}')
    files = [pom]
    if name != 'parent':
        for suffix, content in [('', '.class'), ('-sources', '.java'), ('-javadoc', 'index.html')]:
            artifact = root / 'target' / f'{module}-{version}{suffix}.jar'
            with ZipFile(artifact) as jar:
                if jar.testzip() or not any(path.endswith(content) for path in jar.namelist()):
                    raise SystemExit(f'Invalid archive {artifact}')
                if suffix != '-javadoc' and jar.read('META-INF/LICENSE') != Path('LICENSE').read_bytes():
                    raise SystemExit(f'Unexpected license in {artifact}')
                if any(path.startswith('BOOT-INF/') or path.endswith('.jar') for path in jar.namelist()):
                    raise SystemExit(f'Executable or bundled dependencies in {artifact}')
            files.append(artifact)
    for file in files:
        print(sha256(file.read_bytes()).hexdigest(), '  ', file, sep='')
