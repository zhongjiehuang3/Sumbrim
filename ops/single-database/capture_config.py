"""Read-only selected current configuration capture; writes encrypted-by-caller tar to stdout."""
import argparse,datetime,grp,hashlib,io,json,os,pathlib,pwd,re,stat,subprocess,sys,tarfile
P=pathlib.Path;B=P('/var/lib/application-cluster');
ROUTING_CONFIG_DIRS=(P('/etc/portfolio-apex'),P('/etc/node3-public-relay'),P('/etc/portfolio-monitor'))
MONITOR_CODE_DIRS=(P('/usr/local/lib/portfolio-monitor'),P('/usr/local/lib/portfolio-mobile-metrics'))
PRODUCT_CONFIG_PATH=re.compile(r'/var/lib/application-cluster/brand-release-[0-9]{8}/migration-config/(?:product-runtime\.env|sumbrim\.properties|murmwick\.properties)')
class Refusal(Exception):pass
def need(x):
 if not x:raise Refusal('configuration capture refused')
def allowed(p):
 s=str(p);return any(s==r or s.startswith(r+'/') for r in ['/var/lib/application-cluster/app-config','/var/lib/application-cluster/tls','/var/lib/application-cluster/entry-tls','/var/lib/tomcat/conf','/var/lib/application-cluster/peer','/var/lib/application-cluster/peer-home','/var/lib/application-cluster/private','/var/lib/application-cluster/single-database','/var/lib/application-cluster/system-safety','/etc/mysql','/etc/ssh','/etc/letsencrypt','/etc/sysctl.d','/etc/ufw','/usr/local/lib/systemd/system','/etc/systemd/system','/usr/local/lib/application-cluster','/usr/share/ca-certificates','/etc/ssl','/root/.ssh','/home/ubuntu/.ssh','/var/lib/nginx/entry/private']) or s in ('/var/lib/application-cluster/entry-formal.json','/var/lib/application-cluster/entry-private.json','/etc/vellrill/entry.conf','/etc/monthly-public-quota.json','/usr/local/lib/monthly-public-quota/public_quota.py','/etc/default/tomcat','/etc/systemd/journald.conf.d/40-journal-limits.conf','/etc/nginx/nginx.conf','/etc/nginx/mime.types','/etc/alternatives/my.cnf','/dev/null','/etc/apt/sources.list','/etc/apt/sources.list.d/mysql-official.list','/etc/apt/keyrings/mysql-official.gpg','/usr/share/keyrings/ubuntu-archive-keyring.gpg','/etc/apparmor.d/usr.sbin.mysqld','/etc/apparmor.d/local/usr.sbin.mysqld','/etc/fstab','/etc/sysctl.conf','/etc/nftables.conf','/etc/passwd','/etc/group','/etc/os-release','/usr/lib/os-release','/usr/lib/systemd/system/certbot.service','/usr/lib/systemd/system/certbot.timer','/usr/lib/systemd/system/ufw.service','/usr/lib/systemd/system/nftables.service')
def checkpath(p):
 scoped_path=PRODUCT_CONFIG_PATH.fullmatch(str(p)) or any(p==root or root in p.parents for root in (*ROUTING_CONFIG_DIRS,*MONITOR_CODE_DIRS))
 need(p.is_absolute() and '..' not in p.parts and (allowed(p) or scoped_path));return p
chosen={};visiting=set()
def add(p,follow=True):
 p=checkpath(P(p));need(str(p) not in visiting)
 if str(p) in chosen:return
 visiting.add(str(p));need(p.exists() or p.is_symlink());s=p.lstat();need(stat.S_ISREG(s.st_mode) or stat.S_ISDIR(s.st_mode) or stat.S_ISLNK(s.st_mode));need(s.st_uid==0 or str(p).startswith(('/root/.ssh/','/home/ubuntu/.ssh/','/var/lib/application-cluster/peer-home/')) or (p==B/'peer-home' and s.st_uid==pwd.getpwnam('ssh-tunnel').pw_uid) or (p==P('/etc/inter-node-tunnel/id_ed25519') and stat.S_ISREG(s.st_mode) and stat.S_IMODE(s.st_mode)==0o600 and s.st_nlink==1 and s.st_uid==pwd.getpwnam('cluster-tunnel').pw_uid))
 chosen[str(p)]=p
 if stat.S_ISLNK(s.st_mode) and follow:
  raw=os.readlink(p);target=P(raw) if raw.startswith('/') else p.parent/raw;target=P(os.path.normpath(str(target)));checkpath(target)
  if str(target)!='/dev/null':add(target,True)
 visiting.remove(str(p))
def tree(root):
 p=checkpath(P(root));need(p.exists() and not p.is_symlink() and p.is_dir());add(p)
 for d,dirs,files in os.walk(p,followlinks=False):
  for name in dirs+files:
   q=P(d)/name;add(q)
   if q.is_symlink() and name in dirs:dirs.remove(name)
def optional(p):
 p=P(p)
 if p.exists() or p.is_symlink():add(p)
def collect_product_and_monitoring_configuration(node):
 environment=subprocess.check_output(['systemctl','show','tomcat.service','--property=EnvironmentFiles','--value'],text=True,timeout=15)
 for item in environment.splitlines():
  path=P(item.split(' (',1)[0])
  if PRODUCT_CONFIG_PATH.fullmatch(str(path)) and path.name=='product-runtime.env':
   add(path)
 for name in ('sumbrim.properties','murmwick.properties','murmwick-intelligence.properties','murmwick-security.json',f'sumbrim-node{node}-environment.json'):optional(B/'app-config'/name)
 if node==1:optional(B/'private/single-server2-client.cnf')
 for root in ROUTING_CONFIG_DIRS:
  if root.is_dir():tree(root)
 for root in MONITOR_CODE_DIRS:
  if root.is_dir():
   for source in sorted(root.glob('*.py')):add(source)
 for name in ('portfolio-metrics@'+str(node)+'.service','portfolio-total@'+str(node)+'.service',
              'portfolio-total@'+str(node)+'.socket','portfolio-traffic@'+str(node)+'.service',
              'portfolio-traffic@'+str(node)+'.socket','portfolio-mobile-metrics.service',
              'portfolio-visitor-peer.service','mobile-monitor-proxy.service'):
  addunit(name,required=False)
 optional('/usr/local/lib/application-cluster/node3_monitor_proxy.py')
 for cert in ('zhongjiehuang.com','product-domains'):
  for name in ('fullchain.pem','privkey.pem'):optional(P('/etc/letsencrypt/live')/cert/name)
  optional(P('/etc/letsencrypt/renewal')/(cert+'.conf'))
def addunit(name,required=True):
 r=subprocess.run(['systemctl','show',name,'--property=FragmentPath,DropInPaths,LoadState'],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,text=True,timeout=15,check=True);v=dict(x.split('=',1) for x in r.stdout.splitlines() if '=' in x);fragment=v.get('FragmentPath','')
 if fragment == '/run/systemd/system/'+name and v.get('LoadState') == 'masked':
  # Runtime mask is temporary: capture the persistent unit, not /run.
  candidates=[P('/etc/systemd/system')/name,P('/usr/local/lib/systemd/system')/name,P('/usr/lib/systemd/system')/name]
  present=[p for p in candidates if p.exists() or p.is_symlink()]
  need(present);add(present[0])
 elif not fragment or fragment=='/dev/null':
  local=P('/etc/systemd/system')/name
  if local.exists() or local.is_symlink():add(local)
  elif required:raise Refusal('required unit missing')
 else:
  p=P(fragment)
  # Ubuntu's /lib is a symlink to /usr/lib. Record the actual vendor unit;
  # do not recursively copy arbitrary system unit directories.
  if fragment.startswith('/lib/systemd/system/'):p=p.resolve(strict=True)
  add(p)
 for item in v.get('DropInPaths','').split():add(P(item))
def hash_fd(fd):
 h=hashlib.sha256();os.lseek(fd,0,os.SEEK_SET)
 for b in iter(lambda:os.read(fd,1048576),b''):h.update(b)
 os.lseek(fd,0,os.SEEK_SET);return h.hexdigest()
def system_inventory(node):
 result=subprocess.run(['dpkg-query','-W','-f=${binary:Package}\t${Version}\t${db:Status-Abbrev}\n'],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,text=True,timeout=60,check=True)
 packages=[]
 for line in result.stdout.splitlines():
  parts=line.split('\t');need(len(parts)==3)
  if parts[2].startswith('ii'):packages.append({'package':parts[0],'version':parts[1]})
 need(packages);identities=[]
 for name in ('root','ubuntu','mysql','tomcat','ssh-tunnel'):
  try:u=pwd.getpwnam(name)
  except KeyError:continue
  identities.append({'name':name,'uid':u.pw_uid,'gid':u.pw_gid,'home':u.pw_dir,'shell':u.pw_shell})
 groups=[{'name':g.gr_name,'gid':g.gr_gid,'members':g.gr_mem} for g in grp.getgrall()]
 units={}
 for unit in ('certbot.timer','certbot.service','ufw.service','nftables.service'):
  p=subprocess.run(['systemctl','show',unit,'--property=ActiveState,UnitFileState,LoadState'],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,text=True,timeout=15,check=True)
  units[unit]=dict(x.split('=',1) for x in p.stdout.splitlines() if '=' in x)
 return {'format':'current-system-rebuild-inventory-v1','nodeId':node,'installedPackages':packages,'serviceIdentities':identities,'groups':groups,'unitStates':units,'passwordHashesIncluded':False}
def collect_capacity_evidence():
 root=B/'single-database'
 monitor=json.loads((root/'monitor.json').read_text())
 current=P(monitor['capacityValidationFile'])
 need(current.parent==root)
 expected=monitor['capacityValidationSha256']
 seen=set()
 while True:
  need(current not in seen and len(seen)<64 and current.is_file() and not current.is_symlink())
  seen.add(current)
  contents=current.read_bytes()
  need(hashlib.sha256(contents).hexdigest()==expected)
  add(current)
  parent=json.loads(contents).get('layoutRelocation')
  if parent is None:return
  recorded=P(parent['parentEvidenceFile'])
  need(recorded.is_absolute() and recorded.parent.name==root.name and re.fullmatch(r'capacity-[A-Za-z0-9_-]+\.json',recorded.name))
  # Old receipts keep the path at calibration time. Open their exact, hash-bound
  # filenames inside the current capacity evidence directory.
  current=root/recorded.name
  expected=parent['parentEvidenceSha256']
def main():
 ap=argparse.ArgumentParser();ap.add_argument('--node',type=int,choices=(1,2),required=True);args=ap.parse_args();need(os.geteuid()==0);node=args.node
 entry=B/'entry-formal.json';add(entry);config=json.loads(entry.read_text());need(config.get('nodeId')==node and config.get('databaseTopology')=='single-database')
 apps=config.get('applications')
 need(isinstance(apps,dict) and set(apps)=={'sumbrim','murmwick','ucost','portfolio'})
 for item in apps.values():
  for key in ('certificate','privateKey'):add(P(item[key]))
  host=item.get('hostname','');need(isinstance(host,str) and bool(host) and all(c.isalnum() or c in '.-' for c in host));optional(P('/etc/letsencrypt/renewal')/(host+'.conf'))
 if P('/etc/systemd/system/monthly-public-quota.service').is_file():
  addunit('monthly-public-quota.service')
  add(P('/etc/monthly-public-quota.json'))
  add(P('/usr/local/lib/monthly-public-quota/public_quota.py'))
 optional('/etc/letsencrypt/cli.ini')
 for d in ('pre','post','deploy'):
  hook=P('/etc/letsencrypt/renewal-hooks')/d
  if hook.exists():tree(hook)
 required=['sumbrim.properties','murmwick.properties','vellrill.properties','ucost.properties',
           'mysql-ca.pem','mysql-trust.p12','security/tester-password']
 for name in required:add(B/'app-config'/name)
 add('/etc/default/tomcat');add('/etc/systemd/journald.conf.d/40-journal-limits.conf')
 optional(B/'app-config/security/dbip-country-lite.mmdb')
 entry_include=P('/etc/vellrill/entry.conf')
 if entry_include.exists():
  add(entry_include)
  for name in ('fullchain.pem','privkey.pem'):add(P('/etc/letsencrypt/live')/'vellrill.zhongjiehuang.com'/name)
  add(P('/etc/letsencrypt/renewal')/'vellrill.zhongjiehuang.com.conf')
 for root in (B/'tls',P('/var/lib/tomcat/conf')):tree(root)
 for root in (B/'peer',B/'peer-home'):
  need(root.is_dir() and not root.is_symlink());add(root)
  for d,dirs,files in os.walk(root,followlinks=False):
   for name in files:
    if name in ('id_ed25519','id_ed25519.pub','known_hosts','authorized_keys'):add(P(d)/name)
   dirs[:]=[name for name in dirs if not (P(d)/name).is_symlink()]
 for name in ('id_ed25519','known_hosts'):add(B/'peer'/name)
 peer=pwd.getpwnam('ssh-tunnel')
 need(grp.getgrgid(peer.pw_gid).gr_name=='ssh-tunnel' and P(peer.pw_dir)==B/'peer-home' and (B/'peer-home').resolve(strict=True)==B/'peer-home')
 add(B/'peer-home/.ssh/authorized_keys')
 login='root' if node==1 else 'ubuntu';home=P(pwd.getpwnam(login).pw_dir);optional(home/'.ssh/authorized_keys')
 for name in ('tomcat','inter-node-tunnel','application-admission','nginx','mysql','disk-reserve-monitor','disk-reserve-policy','database-peer-controller'):addunit(name+'.service')
 if node==2:addunit('mysql-health-monitor.service')
 for name in ('tomcat','nginx','mysql','inter-node-tunnel','application-admission','disk-reserve-monitor','disk-reserve-policy','mysql-health-monitor','mobile-monitor-proxy'):
  for folder in P('/etc/systemd/system').glob('*.wants'):
   link=folder/(name+'.service')
   if link.is_symlink():add(link)
 collect_product_and_monitoring_configuration(node)
 for name in ('lab_entry.py','single_database_monitor.py','reserve_observer.py','reserve_policy.py','private_port_guard.py'):add(P('/usr/local/lib/application-cluster')/name)
 optional('/usr/local/lib/application-cluster/mobile_origin.py')
 add(B/'system-safety/reserve.json');add(P('/etc/ssh/sshd_config'));tree('/etc/ssh/sshd_config.d');add(P('/etc/nginx/mime.types'))
 for p in ('/etc/apt/sources.list','/etc/apt/sources.list.d/mysql-official.list','/etc/apt/keyrings/mysql-official.gpg','/usr/share/keyrings/ubuntu-archive-keyring.gpg','/etc/fstab','/etc/sysctl.conf','/etc/passwd','/etc/group','/etc/os-release'):add(P(p))
 for p in ('/etc/apparmor.d/usr.sbin.mysqld','/etc/apparmor.d/local/usr.sbin.mysqld'):
  if node==2:add(P(p))
  else:optional(p)
 for p in ('/etc/nftables.conf',):optional(p)
 for p in ('/etc/sysctl.d','/etc/ufw','/etc/letsencrypt/accounts'):tree(p)
 for unit in ('certbot.timer','certbot.service','ufw.service'):addunit(unit)
 addunit('nftables.service',required=False)
 inventory=system_inventory(node)
 for p in P('/etc/ssh').glob('ssh_host_*_key*'):add(p)
 add('/etc/nginx/nginx.conf')
 if node==2:
  tree('/etc/mysql');add(B/'private/client.cnf')
  for name in ('monitor.json','monitor.token','health-client.cnf'):add(B/'single-database'/name)
  optional(B/'entry-private.json')
  collect_capacity_evidence()
 # Include only directory metadata for ancestors; never recurse over them.
 for p in list(chosen.values()):
  for parent in p.parents:
   if str(parent)=='/':break
   if str(parent) not in chosen:
    s=parent.lstat();need(stat.S_ISDIR(s.st_mode) and not parent.is_symlink());chosen[str(parent)]=parent
 rows=[]
 with tarfile.open(fileobj=sys.stdout.buffer,mode='w|gz',format=tarfile.PAX_FORMAT) as tar:
  for name in sorted(chosen):
   p=chosen[name];s=p.lstat();arc=name.lstrip('/');info=tar.gettarinfo(str(p),arcname=arc);row={'path':arc,'mode':stat.S_IMODE(s.st_mode),'uid':s.st_uid,'gid':s.st_gid}
   if stat.S_ISREG(s.st_mode):
    need(s.st_nlink==1);fd=os.open(p,os.O_RDONLY|os.O_NOFOLLOW);before=os.fstat(fd);need(before.st_dev==s.st_dev and before.st_ino==s.st_ino);digest=hash_fd(fd);row.update(type='file',bytes=s.st_size,sha256=digest);info.type=tarfile.REGTYPE;info.linkname=''
    with os.fdopen(fd,'rb') as f:
     tar.addfile(info,f);after=os.fstat(f.fileno());need((after.st_dev,after.st_ino,after.st_size,after.st_mtime_ns)==(before.st_dev,before.st_ino,before.st_size,before.st_mtime_ns) and hash_fd(f.fileno())==digest)
   elif stat.S_ISDIR(s.st_mode):row['type']='directory';tar.addfile(info)
   elif stat.S_ISLNK(s.st_mode):row.update(type='symlink',target=os.readlink(p));tar.addfile(info)
   else:raise Refusal('unsupported type')
   rows.append(row)
  inventory_body=(json.dumps(inventory,sort_keys=True)+'\n').encode();info=tarfile.TarInfo('SYSTEM_REBUILD_INVENTORY.json');info.size=len(inventory_body);info.mode=0o600;info.uid=0;info.gid=0;tar.addfile(info,io.BytesIO(inventory_body));rows.append({'path':info.name,'mode':info.mode,'uid':0,'gid':0,'type':'file','bytes':len(inventory_body),'sha256':hashlib.sha256(inventory_body).hexdigest()})
  body=(json.dumps({'format':'current-single-database-config-capture-v1','nodeId':node,'capturedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'files':rows,'includesSecrets':True,'excludesBusinessData':True,'excludesWarAndSources':True},sort_keys=True)+'\n').encode();info=tarfile.TarInfo('CONFIG_CAPTURE_MANIFEST.json');info.size=len(body);info.mode=0o600;info.uid=0;info.gid=0;tar.addfile(info,io.BytesIO(body))
if __name__=='__main__':
 try:main()
 except Exception as e:print('Configuration capture refused: '+type(e).__name__,file=sys.stderr);raise SystemExit(1)
