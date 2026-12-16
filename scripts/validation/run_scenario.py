"""Run one production validation scenario against an installer-created runtime.

run_scenario.py <runtime-dir> <scenario>
  scenario: two | solo | minimal | missing | guards | companions
The runtime dir holds: server/ (the loader installer's server install), client/ (its client
install), mods-base/ (release jar, runtime-probe jar, MCA, Guard Villagers, on Forge Architectury,
and every native-character mod the platform has a build of: Villager Recruits and Villager Workers
on Forge), mods-guards/ (the same with Guard Villagers as the only native mod; optional),
mods-minimal/ (the same without Guard Villagers), mods-missing/ (MCA and Guard Villagers without
this mod), mods-companions/ (mods-base with MCA: Crime, Reputation, Quests and Conversations and what they
need; optional), java.txt (the java binary), launcher (the path of launch_client.py)
and run-args.txt (the server's argument files, e.g. "@user_jvm_args.txt @libraries/.../unix_args.txt").
Clients run under `gamescope --backend headless`. Results land in <runtime-dir>/results/<scenario>/.
The worlds, servers and clients are disposable; never point this at a world you want to keep.
"""
import os, sys, time, shutil, subprocess, glob, re
from pathlib import Path

rt = Path(sys.argv[1]).resolve(); scenario = sys.argv[2]
PORT = os.environ.get('MCAMOB_PROBE_PORT', '25576')
os.environ.setdefault('MCAMOB_PROBE_SERVER', '127.0.0.1:' + PORT)
java = (rt / 'java.txt').read_text().strip()
launcher = (rt / 'launcher').read_text().strip()
server = rt / 'server'; out = rt / 'results' / scenario
shutil.rmtree(out, ignore_errors=True); out.mkdir(parents=True)

def reset_server(mods):
    for d in ('world', 'logs', 'mods', 'config', 'crash-reports'):
        shutil.rmtree(server / d, ignore_errors=True)
    shutil.copytree(mods, server / 'mods')
    (server / 'eula.txt').write_text('eula=true\n')
    (server / 'server.properties').write_text('online-mode=false\nserver-port=%s\nserver-ip=127.0.0.1\n'
        'level-type=minecraft\\:flat\ndifficulty=peaceful\nspawn-protection=0\nmax-players=4\n'
        'generate-structures=false\nspawn-monsters=false\nview-distance=6\nsimulation-distance=5\n' % PORT)

def start_server():
    args = (rt / 'run-args.txt').read_text().split()
    log = open(out / 'server-stdout.log', 'w')
    p = subprocess.Popen([java, '-Xmx3G', *args, 'nogui'], cwd=server, stdin=subprocess.PIPE, stdout=log,
                         stderr=subprocess.STDOUT, text=True)
    deadline = time.time() + 300
    while time.time() < deadline:
        latest = server / 'logs' / 'latest.log'
        if latest.exists() and re.search(r'Done \(', latest.read_text(errors='replace')):
            return p
        if p.poll() is not None:
            raise SystemExit('server exited early: %s' % p.returncode)
        time.sleep(2)
    raise SystemExit('server did not start')

def stop_server(p):
    try:
        p.stdin.write('stop\n'); p.stdin.flush()
        p.wait(120)
    except Exception:
        p.kill()
    shutil.copy2(server / 'logs' / 'latest.log', out / 'server.log')

def client(user, mods, extra=(), timeout=900, client_mods=(), packs=(), options=''):
    game = rt / 'games' / user
    shutil.rmtree(game, ignore_errors=True); game.mkdir(parents=True)
    shutil.copytree(mods, game / 'mods')
    for jar in client_mods:
        shutil.copy2(jar, game / 'mods')
    if packs:
        (game / 'resourcepacks').mkdir()
        for pack in packs:
            shutil.copy2(pack, game / 'resourcepacks')
    env = dict(os.environ)
    if options:
        env['MCAMOB_PROBE_OPTIONS'] = options
    cmd = ['gamescope', '--backend', 'headless', '-W', '960', '-H', '640', '--', 'python3', launcher,
           str(rt / 'client'), str(game), user, *extra]
    log = open(out / ('%s-stdout.log' % user), 'w')
    return game, subprocess.Popen(cmd, stdout=log, stderr=subprocess.STDOUT, env=env), time.time() + timeout

def wait_clients(clients):
    for game, p, deadline in clients:
        try:
            p.wait(max(1, deadline - time.time()))
        except subprocess.TimeoutExpired:
            p.kill(); p.wait()
    for game, p, deadline in clients:
        name = game.name
        if (game / 'logs' / 'latest.log').exists():
            shutil.copy2(game / 'logs' / 'latest.log', out / ('%s.log' % name))
        for shot in glob.glob(str(game / 'screenshots' / 'probe-*.png')):
            shutil.copy2(shot, out / ('%s-%s' % (name, os.path.basename(shot))))

if scenario == 'two':
    reset_server(rt / 'mods-base'); s = start_server()
    cs = [client('ProbeOne', rt / 'mods-base'), client('ProbeTwo', rt / 'mods-base')]
    wait_clients(cs); stop_server(s)
elif scenario == 'companions':
    # The family beside this mod: the same two-client run with MCA: Crime, Reputation, Quests and Conversations.
    reset_server(rt / 'mods-companions'); s = start_server()
    cs = [client('ProbeOne', rt / 'mods-companions'), client('ProbeTwo', rt / 'mods-companions')]
    wait_clients(cs); stop_server(s)
elif scenario == 'guards':
    reset_server(rt / 'mods-guards'); s = start_server()
    wait_clients([client('ProbeGuards', rt / 'mods-guards')]); stop_server(s)
elif scenario == 'minimal':
    reset_server(rt / 'mods-minimal'); s = start_server()
    wait_clients([client('ProbeMinimal', rt / 'mods-minimal', timeout=600)]); stop_server(s)
elif scenario == 'missing':
    reset_server(rt / 'mods-base'); s = start_server()
    wait_clients([client('ProbeMissing', rt / 'mods-missing', timeout=240)]); stop_server(s)
elif scenario.startswith('regress-') and scenario.endswith('-solo'):
    # The regression probe in single player: a world the dedicated server writes, opened by RegressOne alone.
    mods = rt / ('mods-regress-' + scenario.split('-')[1])
    reset_server(mods); (server / 'defaultconfigs' / 'mcamobcompat-server.toml').unlink(missing_ok=True)
    s = start_server(); stop_server(s)
    game = rt / 'games' / 'RegressOne'
    shutil.rmtree(game, ignore_errors=True); (game / 'saves').mkdir(parents=True)
    shutil.copytree(server / 'world', game / 'saves' / 'regress-solo')
    shutil.copytree(mods, game / 'mods')
    log = open(out / 'RegressOne-stdout.log', 'w')
    p = subprocess.Popen(['gamescope', '--backend', 'headless', '-W', '960', '-H', '640', '--', 'python3', launcher,
                          str(rt / 'client'), str(game), 'RegressOne', '--solo', 'regress-solo'], stdout=log, stderr=subprocess.STDOUT)
    wait_clients([(game, p, time.time() + 900)])
elif scenario.startswith('regress-'):
    # regress-<set>[-fa]: the regression probe on mods-regress-<set>. RegressOne drives, RegressTwo observes and edits
    # another recruit; then the same world is restarted and RegressPersist checks what it kept. -fa adds the client
    # mods and resource packs listed in regress-fa/ (client-mods/*.jar, packs/*.zip, in that order of packs).
    tag = scenario.split('-')[1]
    mods = rt / ('mods-regress-' + tag)
    extra_mods, packs, options = (), (), ''
    if scenario.endswith('-fa'):
        fa = rt / 'regress-fa'
        extra_mods = sorted(glob.glob(str(fa / 'client-mods' / '*.jar')))
        packs = [Path(p) for p in (fa / 'packs.txt').read_text().split('\n') if p.strip()]
        options = 'resourcePacks:["vanilla","mod_resources",' + ','.join('"file/%s"' % p.name for p in packs) + ']\n'
    reset_server(mods)
    native = server / 'defaultconfigs' / 'mcamobcompat-server.toml'
    native.unlink(missing_ok=True)
    if '-native' in scenario:
        # The control: the same mods and world with every character bridge off, so each mob is its native self.
        native.parent.mkdir(exist_ok=True)
        native.write_text('[guard_villagers]\n\ttreatGuardsAsMcaGuards = false\n[recruits]\n\tmcaCharacters = false\n'
                          '[pillagers]\n\tenabled = false\n[illagers]\n\tenabled = false\n')
    s = start_server()
    cs = [client('RegressOne', mods, timeout=600, client_mods=extra_mods, packs=packs, options=options)]
    time.sleep(20)
    cs.append(client('RegressTwo', mods, timeout=600, client_mods=extra_mods, packs=packs, options=options))
    wait_clients(cs); stop_server(s)
    shutil.copy2(out / 'server.log', out / 'server-phase1.log')
    (server / 'logs' / 'latest.log').unlink(missing_ok=True)  # or the restart would look 'Done' at once
    s = start_server()
    wait_clients([client('RegressPersist', mods, timeout=300, client_mods=extra_mods, packs=packs, options=options)])
    stop_server(s)
elif scenario.startswith('crouch'):
    # crouch[-carryon][-rebind][-disabled][-solo]: the crouch-click probe (CrouchProbe) on mods-crouch, or
    # mods-crouch-carryon with Carry On, whose carry key shares sneak's key unless -rebind moves it to left alt.
    # -disabled sets [carry_on] carryCharacters = false. -solo opens a copy of the world in single player instead of
    # joining the dedicated server.
    mods = rt / ('mods-crouch-carryon' if '-carryon' in scenario else 'mods-crouch')
    # -rebind: the probe rebinds the carry key itself, as the Controls screen does. An options.txt line does not
    # serve: Forge ignored it, and NeoForge failed to load the whole file.
    options = ''
    if '-rebind' in scenario:
        os.environ['MCAMOB_PROBE_CARRY_KEY'] = 'key.keyboard.left.alt'
    reset_server(mods)
    defaults = server / 'defaultconfigs' / 'mcamobcompat-server.toml'
    defaults.unlink(missing_ok=True)
    if '-disabled' in scenario:
        defaults.parent.mkdir(exist_ok=True)
        defaults.write_text('[carry_on]\n\tcarryCharacters = false\n')
    if scenario.endswith('-solo'):
        s = start_server(); stop_server(s)
        game = rt / 'games' / 'CrouchSolo'
        shutil.rmtree(game, ignore_errors=True); (game / 'saves').mkdir(parents=True)
        shutil.copytree(server / 'world', game / 'saves' / 'crouch-solo')
        shutil.copytree(mods, game / 'mods')
        env = dict(os.environ, MCAMOB_PROBE_OPTIONS=options)
        log = open(out / 'CrouchSolo-stdout.log', 'w')
        p = subprocess.Popen(['gamescope', '--backend', 'headless', '-W', '960', '-H', '640', '--', 'python3', launcher,
                              str(rt / 'client'), str(game), 'CrouchSolo', '--solo', 'crouch-solo'],
                             stdout=log, stderr=subprocess.STDOUT, env=env)
        wait_clients([(game, p, time.time() + 900)])
    else:
        s = start_server()
        wait_clients([client('CrouchOne', mods, timeout=900, options=options)]); stop_server(s)
elif scenario == 'solo':
    # A disposable single-player world: the dedicated server writes it, the client opens a copy.
    reset_server(rt / 'mods-base'); s = start_server(); stop_server(s)
    game = rt / 'games' / 'ProbeSolo'
    shutil.rmtree(game, ignore_errors=True); (game / 'saves').mkdir(parents=True)
    shutil.copytree(server / 'world', game / 'saves' / 'probe-solo')
    shutil.copytree(rt / 'mods-base', game / 'mods')
    log = open(out / 'ProbeSolo-stdout.log', 'w')
    p = subprocess.Popen(['gamescope', '--backend', 'headless', '-W', '960', '-H', '640', '--', 'python3', launcher,
                          str(rt / 'client'), str(game), 'ProbeSolo', '--solo', 'probe-solo'], stdout=log, stderr=subprocess.STDOUT)
    wait_clients([(game, p, time.time() + 900)])
for f in sorted(out.glob('*.log')):
    lines = [l.rstrip() for l in open(f, errors='replace') if 'RUNTIME_PROBE' in l or 'Disconnected' in l
             or 'disconnect' in l.lower() and 'proxy_pair' in l]
    if lines:
        print('==', f.name)
        for l in lines: print('  ', l[-260:])
