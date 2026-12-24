export type CatalogCategory = 'excel' | 'cmd' | 'powershell' | 'mouse' | 'tests';

export interface CatalogItem {
  id: string;
  category: CatalogCategory;
  title: string;
  payload: string;
  note: string;
  isMousePattern?: boolean;
  pressEnter?: boolean;
}

/** Wraps a PowerShell command so it executes cleanly inside Windows CMD (cmd.exe). */
export function wrapPowerShellForCmd(cmd: string): string {
  const escaped = cmd.replace(/"/g, '\\"');
  return `powershell -NoProfile -Command "${escaped}"`;
}

function buildExcelItems(): CatalogItem[] {
  const list: CatalogItem[] = [];
  const curated: [string, string, string][] = [
    ['Sum Range', '=SUM(B2:B20)', 'Adds numeric values in B2:B20'],
    ['Average Range', '=AVERAGE(B2:B20)', 'Arithmetic mean of B2:B20'],
    ['Median Value', '=MEDIAN(B2:B20)', 'Middle value ignoring outliers'],
    ['Minimum Value', '=MIN(B2:B20)', 'Lowest number in range'],
    ['Maximum Value', '=MAX(B2:B20)', 'Highest number in range'],
    ['Count Numeric', '=COUNT(B2:B20)', 'Counts numeric cells only'],
    ['Count Non-Empty', '=COUNTA(A2:A20)', 'Counts populated cells'],
    ['Count Blanks', '=COUNTBLANK(B2:B20)', 'Finds missing entries'],
    ['Variance Sample', '=VAR.S(B2:B20)', 'Sample variance of values'],
    ['Std Dev Sample', '=STDEV.S(B2:B20)', 'Standard deviation of sample'],
    ['90th Percentile', '=PERCENTILE.INC(B2:B20,0.9)', '90th percentile cutoff'],
    ['Safe Division', '=IFERROR(B2/C2,0)', 'Divides without #DIV/0! error'],
    ['XLOOKUP Exact', '=XLOOKUP(A2,E:E,F:F,"Not Found")', 'Modern exact lookup'],
    ['INDEX MATCH', '=INDEX(F2:F50,MATCH(A2,E2:E50,0))', 'Classic two-way lookup'],
    ['Unique Values', '=UNIQUE(A2:A50)', 'Extracts distinct list'],
    ['Sort Ascending', '=SORT(A2:C50,2,1)', 'Sorts by 2nd column ascending'],
    ['Sort Descending', '=SORT(A2:C50,2,-1)', 'Sorts by 2nd column descending'],
    ['Filter Positive', '=FILTER(A2:C50,B2:B50>0,"None")', 'Filters rows above zero'],
    ['Trim & Proper', '=PROPER(TRIM(A2))', 'Fixes extra spaces and case'],
    ['Clean Non-Print', '=CLEAN(TRIM(A2))', 'Strips hidden line breaks'],
    ['Uppercase Code', '=UPPER(TRIM(A2))', 'Normalizes ID codes'],
    ['Lowercase Email', '=LOWER(TRIM(A2))', 'Normalizes email addresses'],
    ['Join With Comma', '=TEXTJOIN(", ",TRUE,A2:A10)', 'Joins non-empty text cells'],
    ['Current Date', '=TODAY()', 'Dynamic current date'],
    ['Current Timestamp', '=NOW()', 'Dynamic date and time'],
    ['End of Month', '=EOMONTH(A2,0)', 'Last day of the month'],
    ['Workdays Between', '=NETWORKDAYS(A2,B2)', 'Business days excluding weekends'],
    ['Age In Years', '=INT(YEARFRAC(A2,TODAY()))', 'Calculates whole years'],
    ['Loan Payment', '=PMT(0.06/12,60,-25000)', 'Monthly loan payment'],
    ['Net Present Value', '=NPV(0.08,B2:B6)+B1', 'Discounted cash flow NPV'],
    ['Internal Rate Return', '=IRR(B2:B7)', 'Project return rate'],
    ['Compound Growth', '=(E2/B2)^(1/4)-1', '4-period CAGR formula'],
    ['Percent Change', '=IFERROR((C2-B2)/B2,0)', 'Period-over-period growth'],
    ['Running Total', '=SUM($B$2:B2)', 'Cumulative sum down column'],
    ['Rank Descending', '=RANK.EQ(B2,$B$2:$B$20,0)', 'Highest value ranked #1'],
    ['Duplicate Flag', '=IF(COUNTIF($A$2:$A$50,A2)>1,"DUP","OK")', 'Flags duplicate keys'],
    ['Email Check', '=IF(AND(ISNUMBER(FIND("@",A2)),ISNUMBER(FIND(".",A2))),"Valid","Check")', 'Basic email sanity test'],
    ['Extract Domain', '=MID(A2,FIND("@",A2)+1,100)', 'Gets domain from email'],
    ['Quarter Label', '="Q"&ROUNDUP(MONTH(A2)/3,0)&" "&YEAR(A2)', 'Converts date to Q1-Q4'],
    ['Weekday Name', '=TEXT(A2,"dddd")', 'Shows Monday-Sunday'],
    ['Round To Two', '=ROUND(B2,2)', 'Standard currency rounding'],
    ['Round Up 5', '=CEILING.MATH(B2,5)', 'Rounds up to nearest 5'],
    ['Status Bucket', '=IFS(B2>=1000,"High",B2>=500,"Mid",TRUE,"Low")', 'Multi-tier label'],
    ['Sum If Positive', '=SUMIF(B2:B50,">0")', 'Adds positive numbers only'],
    ['Count High', '=COUNTIF(B2:B50,">1000")', 'Counts rows over 1000'],
    ['Average Active', '=AVERAGEIF(C2:C50,"Active",B2:B50)', 'Conditional mean'],
    ['Random Test Value', '=RANDBETWEEN(1000,9999)', 'Generates sample integer'],
    ['Len Char Count', '=LEN(TRIM(A2))', 'Counts clean characters'],
    ['Split First Name', '=LEFT(TRIM(A2),FIND(" ",TRIM(A2)&" ")-1)', 'Gets first word'],
    ['ISO Week Number', '=ISOWEEKNUM(A2)', 'Returns ISO week 1-53'],
  ];

  curated.forEach(([title, payload, note], i) => {
    list.push({ id: `xl-c-${i + 1}`, category: 'excel', title, payload, note, pressEnter: true });
  });

  const funcs: [string, string][] = [
    ['SUM', 'Total sum'],
    ['AVERAGE', 'Column mean'],
    ['MEDIAN', 'Middle value'],
    ['MIN', 'Minimum value'],
    ['MAX', 'Maximum value'],
    ['COUNT', 'Numeric count'],
    ['COUNTA', 'Non-empty count'],
    ['STDEV.S', 'Sample std dev'],
    ['VAR.S', 'Sample variance'],
    ['GEOMEAN', 'Geometric mean'],
  ];
  const cols = ['B', 'C', 'D', 'E'];
  const ranges: [number, number][] = [
    [2, 12],
    [2, 24],
    [2, 36],
    [2, 50],
    [2, 100],
  ];

  let counter = 1;
  outer: for (const [fn, desc] of funcs) {
    for (const col of cols) {
      for (const [r1, r2] of ranges) {
        if (list.length >= 250) break outer;
        list.push({
          id: `xl-g-${counter++}`,
          category: 'excel',
          title: `${fn} (${col}${r1}:${col}${r2})`,
          payload: `=${fn}(${col}${r1}:${col}${r2})`,
          note: `${desc} across rows ${r1}-${r2} in column ${col}`,
          pressEnter: true,
        });
      }
    }
  }
  return list;
}

function buildCmdItems(): CatalogItem[] {
  const list: CatalogItem[] = [];
  const curated: [string, string, string][] = [
    ['Windows Version', 'ver', 'Prints OS build number'],
    ['Host & User', 'hostname && whoami', 'Shows computer name and user'],
    ['System Info Summary', 'systeminfo | findstr /B /C:"OS Name" /C:"OS Version" /C:"Total Physical Memory"', 'Fast OS and RAM readout'],
    ['IP Config Brief', 'ipconfig', 'Shows active network adapters'],
    ['IP Config Full', 'ipconfig /all', 'Detailed DNS, MAC, and DHCP info'],
    ['Listening Ports', 'netstat -an | findstr LISTENING', 'Lists open local ports'],
    ['Established Links', 'netstat -an | findstr ESTABLISHED', 'Shows active TCP connections'],
    ['ARP Table', 'arp -a', 'Shows local LAN neighbors'],
    ['Routing Table', 'route print -4', 'Shows IPv4 routes'],
    ['DNS Cache', 'ipconfig /displaydns | more', 'Views cached DNS records'],
    ['Wi-Fi Signal Info', 'netsh wlan show interfaces', 'Checks Wi-Fi SSID and signal'],
    ['Ping Localhost', 'ping -n 3 127.0.0.1', 'Verifies local TCP/IP stack'],
    ['Ping DNS 8.8.8.8', 'ping -n 2 8.8.8.8', 'Checks internet reachability'],
    ['DNS Lookup Google', 'nslookup google.com', 'Tests DNS resolution'],
    ['Process List', 'tasklist /FI "STATUS eq running"', 'Lists running programs'],
    ['Tasklist Sorted Mem', 'tasklist | sort /+65 | more', 'Shows memory-heavy tasks'],
    ['Windows Services', 'sc query state= all | findstr SERVICE_NAME', 'Lists installed services'],
    ['Running Services', 'net start', 'Shows started Windows services'],
    ['Disk Volume Info', 'vol C:', 'Shows C: drive label and serial'],
    ['Current Date & Time', 'echo %DATE% %TIME%', 'Prints local timestamp'],
    ['Environment Vars', 'set | sort | more', 'Lists session environment vars'],
    ['PATH Entries', 'echo %PATH%', 'Prints executable search path'],
    ['User Profile Dir', 'dir "%USERPROFILE%"', 'Lists user home directory'],
    ['Documents List', 'dir "%USERPROFILE%\\Documents" /o-d', 'Newest files in Documents'],
    ['Downloads List', 'dir "%USERPROFILE%\\Downloads" /o-d', 'Newest files in Downloads'],
    ['Desktop List', 'dir "%USERPROFILE%\\Desktop"', 'Lists Desktop shortcuts/files'],
    ['Scheduled Tasks', 'schtasks /query /fo TABLE | more', 'Lists scheduled Windows tasks'],
    ['Driver Query Brief', 'driverquery /fo table | more', 'Lists installed drivers'],
    ['Power Schemes', 'powercfg /list', 'Shows active power schemes'],
    ['Whoami Privileges', 'whoami /priv', 'Lists current token privileges'],
    ['Network Shares', 'net view', 'Shows visible LAN shares'],
    ['Local Users', 'net user', 'Lists local user accounts'],
    ['Local Admins', 'net localgroup Administrators', 'Lists local administrators'],
    ['Check Disk Space', 'wmic logicaldisk get caption,freespace,size', 'Shows free space per drive'],
    ['CPU Summary', 'wmic cpu get name,numberofcores,loadpercentage', 'CPU model and current load'],
    ['RAM Summary', 'wmic memorychip get capacity,speed,manufacturer', 'Installed RAM sticks'],
    ['BIOS Info', 'wmic bios get manufacturer,smbiosbiosversion', 'BIOS vendor and version'],
    ['OS Install Info', 'wmic os get caption,version,lastbootuptime', 'OS version and last boot'],
    ['Color Matrix Green', 'color 0A', 'Switches CMD text to green'],
    ['Color Cyan', 'color 0B', 'Switches CMD text to cyan'],
    ['Color Amber', 'color 0E', 'Switches CMD text to yellow'],
    ['Color Default', 'color 07', 'Restores default gray text'],
    ['Clear Screen', 'cls', 'Clears Command Prompt window'],
    ['Open File Explorer', 'explorer .', 'Opens current folder in Explorer'],
    ['Directory Tree', 'tree "%USERPROFILE%\\Documents" /a', 'ASCII folder tree'],
  ];

  curated.forEach(([title, payload, note], i) => {
    list.push({ id: `cmd-c-${i + 1}`, category: 'cmd', title, payload, note, pressEnter: true });
  });

  const folders: [string, string][] = [
    ['Documents', '%USERPROFILE%\\Documents'],
    ['Downloads', '%USERPROFILE%\\Downloads'],
    ['Desktop', '%USERPROFILE%\\Desktop'],
    ['Pictures', '%USERPROFILE%\\Pictures'],
    ['Music', '%USERPROFILE%\\Music'],
    ['Videos', '%USERPROFILE%\\Videos'],
    ['Temp', '%TEMP%'],
    ['Home', '%USERPROFILE%'],
  ];
  const dirActions: [string, (p: string) => string][] = [
    ['List Wide', (p) => `dir "${p}" /w`],
    ['List Newest', (p) => `dir "${p}" /o-d`],
    ['List Largest', (p) => `dir "${p}" /o-s`],
    ['List Folders', (p) => `dir "${p}" /ad`],
    ['List Files', (p) => `dir "${p}" /a-d`],
    ['List Text Files', (p) => `dir "${p}\\*.txt"`],
    ['List Excel Files', (p) => `dir "${p}\\*.xlsx"`],
    ['List CSV Files', (p) => `dir "${p}\\*.csv"`],
    ['List PDF Files', (p) => `dir "${p}\\*.pdf"`],
    ['List Scripts', (p) => `dir "${p}\\*.ps1"`],
    ['Tree Brief', (p) => `tree "${p}" /a`],
    ['Count Items', (p) => `dir "${p}" /b | find /c /v ""`],
  ];

  let counter = 1;
  for (const [fname, fpath] of folders) {
    for (const [aname, build] of dirActions) {
      if (list.length >= 250) break;
      list.push({
        id: `cmd-d-${counter++}`,
        category: 'cmd',
        title: `${fname}: ${aname}`,
        payload: build(fpath),
        note: 'Pure CMD command (no PowerShell needed)',
        pressEnter: true,
      });
    }
  }

  const netTargets = ['127.0.0.1', '1.1.1.1', '8.8.8.8', '9.9.9.9', 'google.com', 'microsoft.com', 'github.com', 'cloudflare.com'];
  const netCmds: [string, (h: string) => string][] = [
    ['Ping 1x', (h) => `ping -n 1 ${h}`],
    ['Ping 3x', (h) => `ping -n 3 ${h}`],
    ['NSLookup', (h) => `nslookup ${h}`],
    ['Tracert Fast', (h) => `tracert -h 5 -w 500 ${h}`],
  ];
  for (const h of netTargets) {
    for (const [nname, build] of netCmds) {
      if (list.length >= 250) break;
      list.push({
        id: `cmd-n-${counter++}`,
        category: 'cmd',
        title: `${nname} ${h}`,
        payload: build(h),
        note: 'Network check in CMD',
        pressEnter: true,
      });
    }
  }

  const colors = ['0A', '0B', '0C', '0D', '0E', '0F', '1F', '2E', '3F', '4F', '5F', '60', '70', '8F', '9F', '07'];
  const simpleChecks = ['ver', 'date /t', 'time /t', 'whoami', 'hostname', 'vol C:'];
  for (const c of colors) {
    for (const sc of simpleChecks) {
      if (list.length >= 250) break;
      list.push({
        id: `cmd-t-${counter++}`,
        category: 'cmd',
        title: `Color ${c} + ${sc}`,
        payload: `color ${c} && ${sc}`,
        note: 'Themes console and runs safe check',
        pressEnter: true,
      });
    }
  }

  return list;
}

function buildPowerShellItems(): CatalogItem[] {
  const list: CatalogItem[] = [];
  const curated: [string, string, string][] = [
    ['OS & Uptime', 'Get-ComputerInfo | Select-Object WindowsProductName, WindowsVersion, OsUptime', 'Run inside PowerShell'],
    ['System Drives', 'Get-PSDrive -PSProvider FileSystem | Select-Object Name, Used, Free', 'Disk usage summary'],
    ['Top 10 CPU Processes', 'Get-Process | Sort-Object CPU -Descending | Select-Object -First 10 Name, Id, CPU', 'Finds heaviest CPU apps'],
    ['Top 10 RAM Processes', 'Get-Process | Sort-Object WorkingSet64 -Descending | Select-Object -First 10 Name, Id, WorkingSet64', 'Finds heaviest RAM apps'],
    ['Running Services', "Get-Service | Where-Object { $_.Status -eq 'Running' } | Select-Object -First 20 Name, DisplayName", 'Active Windows services'],
    ['Stopped Auto Services', "Get-Service | Where-Object { $_.StartType -eq 'Automatic' -and $_.Status -ne 'Running' }", 'Checks services that failed to start'],
    ['Active Network Adapters', "Get-NetAdapter | Where-Object Status -eq 'Up' | Select-Object Name, InterfaceDescription, LinkSpeed", 'Link speeds and status'],
    ['IPv4 Addresses', 'Get-NetIPAddress -AddressFamily IPv4 | Select-Object InterfaceAlias, IPAddress', 'Current IPv4 config'],
    ['DNS Cache Preview', 'Get-DnsClientCache | Select-Object -First 20 Entry, Data', 'Recently resolved hosts'],
    ['Listening TCP Ports', 'Get-NetTCPConnection -State Listen | Select-Object -First 20 LocalAddress, LocalPort', 'Ports listening locally'],
    ['Recent HotFixes', 'Get-HotFix | Sort-Object InstalledOn -Descending | Select-Object -First 10 HotFixID, Description, InstalledOn', 'Windows updates history'],
    ['CPU Details', 'Get-CimInstance Win32_Processor | Select-Object Name, NumberOfCores, MaxClockSpeed, LoadPercentage', 'Processor hardware readout'],
    ['BIOS Info', 'Get-CimInstance Win32_BIOS | Select-Object Manufacturer, SMBIOSBIOSVersion, ReleaseDate', 'Firmware details'],
    ['RAM Modules', 'Get-CimInstance Win32_PhysicalMemory | Select-Object Manufacturer, Capacity, Speed', 'Memory modules'],
    ['Time Zone', 'Get-TimeZone', 'Prints active system timezone'],
    ['Current Date ISO', "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'", 'Formatted timestamp'],
    ['PowerShell Version', '$PSVersionTable', 'Shows PowerShell runtime info'],
    ['Battery Status', 'Get-CimInstance Win32_Battery | Select-Object Name, EstimatedChargeRemaining, BatteryStatus', 'Laptop battery percentage'],
    ['Test Internet 443', 'Test-NetConnection -ComputerName 1.1.1.1 -Port 443', 'Checks HTTPS connectivity'],
    ['Startup Items', 'Get-CimInstance Win32_StartupCommand | Select-Object Name, Command, Location', 'Apps launching on sign-in'],
    ['Event Errors (Last 10)', "Get-WinEvent -FilterHashtable @{LogName='Application'; Level=2} -MaxEvents 10 | Select-Object TimeCreated, ProviderName, Message", 'Recent app errors'],
    ['System Errors (Last 10)', "Get-WinEvent -FilterHashtable @{LogName='System'; Level=2} -MaxEvents 10 | Select-Object TimeCreated, ProviderName, Message", 'Recent system errors'],
    ['Scheduled Tasks Ready', "Get-ScheduledTask | Where-Object State -eq 'Ready' | Select-Object -First 15 TaskName, TaskPath", 'Ready background tasks'],
    ['Volumes & Health', 'Get-Volume | Select-Object DriveLetter, FileSystemLabel, HealthStatus, SizeRemaining', 'Disk health summary'],
    ['Clear Host', 'Clear-Host', 'Clears PowerShell screen'],
  ];

  curated.forEach(([title, payload, note], i) => {
    list.push({ id: `ps-c-${i + 1}`, category: 'powershell', title: `[PS] ${title}`, payload, note, pressEnter: true });
  });

  const psFolders = ['Documents', 'Downloads', 'Desktop', 'Pictures', 'Videos', 'Music'];
  const psExts = ['*.xlsx', '*.csv', '*.pdf', '*.txt', '*.ps1', '*.json', '*.png', '*.docx'];
  const sortModes: [string, string][] = [
    ['Newest', 'LastWriteTime -Descending'],
    ['Largest', 'Length -Descending'],
    ['Name', 'Name'],
  ];

  let counter = 1;
  for (const f of psFolders) {
    for (const ext of psExts) {
      for (const [sn, sc] of sortModes) {
        if (list.length >= 250) break;
        list.push({
          id: `ps-f-${counter++}`,
          category: 'powershell',
          title: `[PS] ${f} ${ext} (${sn})`,
          payload: `Get-ChildItem -Path "$HOME\\${f}" -Filter '${ext}' -ErrorAction SilentlyContinue | Sort-Object ${sc} | Select-Object -First 15 Name, Length, LastWriteTime`,
          note: 'Read-only PowerShell file query',
          pressEnter: true,
        });
      }
    }
  }

  const metrics = [5, 10, 15, 20, 25, 30, 40, 50];
  const sorts = ['CPU', 'WorkingSet64', 'Handles', 'StartTime', 'Id', 'ProcessName'];
  for (const m of metrics) {
    for (const s of sorts) {
      if (list.length >= 250) break;
      list.push({
        id: `ps-p-${counter++}`,
        category: 'powershell',
        title: `[PS] Top ${m} Processes by ${s}`,
        payload: `Get-Process | Sort-Object ${s} -Descending | Select-Object -First ${m} Name, Id, CPU, WorkingSet64`,
        note: 'Process snapshot in PowerShell',
        pressEnter: true,
      });
    }
  }

  for (const st of ['Running', 'Stopped']) {
    for (const m of metrics) {
      if (list.length >= 250) break;
      list.push({
        id: `ps-s-${counter++}`,
        category: 'powershell',
        title: `[PS] First ${m} ${st} Services`,
        payload: `Get-Service | Where-Object Status -eq '${st}' | Select-Object -First ${m} Name, DisplayName, StartType`,
        note: 'Service state filter',
        pressEnter: true,
      });
    }
  }

  const hosts = ['1.1.1.1', '8.8.8.8', 'google.com', 'microsoft.com', 'github.com', 'cloudflare.com'];
  for (const h of hosts) {
    for (const port of [53, 80, 443]) {
      if (list.length >= 250) break;
      list.push({
        id: `ps-n-${counter++}`,
        category: 'powershell',
        title: `[PS] Test Port ${port} on ${h}`,
        payload: `Test-NetConnection -ComputerName '${h}' -Port ${port} | Select-Object ComputerName, RemotePort, TcpTestSucceeded`,
        note: 'Safe TCP reachability check',
        pressEnter: true,
      });
    }
  }

  return list;
}

function buildMouseItems(): CatalogItem[] {
  const list: CatalogItem[] = [];
  const basePatterns: [string, string, string][] = [
    ['Figure-8 Smooth Glide', 'PATTERN:FIGURE8', 'Curved human figure-eight across active window'],
    ['Diamond Corner Sweep', 'PATTERN:DIAMOND', 'Visits four quadrants with ease-in/out'],
    ['Reading Sweep + Scroll', 'PATTERN:READING_SWEEP', 'Glides across text line, scrolls down, re-reads'],
    ['Scroll Burst Down', 'PATTERN:SCROLL_BURST_DOWN', '3-5 scroll ticks down + reading pause + re-read'],
    ['Scroll Burst Up', 'PATTERN:SCROLL_BURST_UP', 'Smooth scroll back up 4 ticks'],
    ['Micro Hand Drift', 'PATTERN:MICRO_DRIFT', 'Subtle 20-30px natural hand nudge'],
    ['Gentle Left Click', 'PATTERN:LEFT_CLICK', 'Single left mouse click'],
    ['Double Click', 'PATTERN:DOUBLE_CLICK', 'Human-timed double click'],
    ['Context Right Click', 'PATTERN:RIGHT_CLICK', 'Opens right-click menu'],
    ['Dead-Zone Rest (15s)', 'PATTERN:REST_15S', 'Cursor stays completely still while reading'],
  ];
  const speeds = ['Slow', 'Normal', 'Brisk'];
  const contexts = ['Spreadsheet', 'Browser', 'Document', 'Dashboard', 'PDF Review'];

  let idx = 1;
  for (const [name, code, note] of basePatterns) {
    for (const sp of speeds) {
      for (const ctx of contexts) {
        if (list.length >= 150) break;
        list.push({
          id: `ms-${idx++}`,
          category: 'mouse',
          title: `${name} (${sp} · ${ctx})`,
          payload: code,
          note,
          isMousePattern: true,
          pressEnter: false,
        });
      }
    }
  }
  return list;
}

function buildTestItems(): CatalogItem[] {
  const list: CatalogItem[] = [];
  const curated: [string, string, string][] = [
    ['Caps Lock Case Check', 'AaBbCcDdEeFfGgHh', 'Should show alternating Upper/lower cleanly — if inverted, Caps Lock is ON'],
    ['Anti-Repeat Key Test', '11223344556677889900', 'Verifies Bluetooth key-up never sticks or outputs CCCC'],
    ['Shift Symbols Check', '!@#$%^&*()_+-={}[]|;:\',.<>/?', 'Verifies shifted HID mapping on US keyboard'],
    ['CMD Shell Probe', 'echo CMD_OK && ver && whoami', 'Runs cleanly ONLY in Command Prompt'],
    ['PowerShell Shell Probe', "Write-Output 'PS_OK'; $PSVersionTable.PSVersion", 'Runs cleanly in PowerShell'],
    ['Excel Formula Check', '=2+2*5', 'Should evaluate to 12 in an Excel cell'],
    ['Mixed Case Cmdlet Test', "Get-Date -Format 'HH:mm:ss'", 'Checks exact mixed-case typing in PowerShell'],
    ['Quick Alpha Pangram', 'The quick brown fox jumps over the lazy dog.', 'Tests every letter A-Z cleanly'],
    ['Double-Letter Test', 'Mississippi committee bookkeeping balloon', 'Stresses repeated-character key release'],
    ['Path Backslash Test', 'C:\\Users\\Public\\Documents', 'Checks backslash key mapping'],
  ];

  curated.forEach(([title, payload, note], i) => {
    list.push({ id: `tst-c-${i + 1}`, category: 'tests', title, payload, note, pressEnter: false });
  });

  const testPhrases: [string, string][] = [
    ['Alpha Check', 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'],
    ['Lower Check', 'abcdefghijklmnopqrstuvwxyz'],
    ['Digits Check', '0123456789 9876543210'],
    ['Bracket Check', '() [] {} <>'],
    ['Quote Check', '\'single\' "double" `backtick`'],
    ['Excel Ref Check', '=$A$1+B2*C$3'],
    ['CMD Echo Check', 'echo TEST_OK %TIME%'],
    ['PS Output Check', "Write-Host 'OK' -ForegroundColor Green"],
    ['Operator Check', '+ - * / = != <= >= && ||'],
  ];

  let counter = 1;
  for (let round = 1; round <= 10; round++) {
    for (const [t, p] of testPhrases) {
      if (list.length >= 100) break;
      list.push({
        id: `tst-r-${counter++}`,
        category: 'tests',
        title: `${t} (#${round})`,
        payload: p,
        note: 'Exact-mode typing verification test (zero typos injected)',
        pressEnter: false,
      });
    }
  }
  return list;
}

export const CATALOG_ITEMS: CatalogItem[] = [
  ...buildExcelItems(),
  ...buildCmdItems(),
  ...buildPowerShellItems(),
  ...buildMouseItems(),
  ...buildTestItems(),
];

export function countCatalogByCategory(category: 'all' | CatalogCategory): number {
  if (category === 'all') return CATALOG_ITEMS.length;
  return CATALOG_ITEMS.filter((item) => item.category === category).length;
}
