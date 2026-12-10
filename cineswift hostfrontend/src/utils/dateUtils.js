// Dedicated Local Date Formatting & Calendar Logic (Zero UTC shifts)
// Authoritative weekly schedules start on Friday (getDay() === 5) and end on Thursday (getDay() === 4)

export const formatLocalYMD = (d) => {
  const dateObj = d instanceof Date ? d : new Date(d);
  const year = dateObj.getFullYear();
  const month = String(dateObj.getMonth() + 1).padStart(2, '0');
  const day = String(dateObj.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

export const parseLocalYMD = (str) => {
  if (!str) return new Date();
  if (str instanceof Date) return str;
  const parts = String(str).split('T')[0].split('-');
  if (parts.length === 3) {
    const y = parseInt(parts[0], 10);
    const m = parseInt(parts[1], 10) - 1;
    const d = parseInt(parts[2], 10);
    return new Date(y, m, d, 12, 0, 0); // Noon prevents any DST or midnight edge boundary shifts
  }
  return new Date(str);
};

export function snapToFriday(dateInput) {
  const d = parseLocalYMD(dateInput);
  const day = d.getDay(); // 0 is Sunday, 5 is Friday, 6 is Saturday
  if (day === 5) {
    return formatLocalYMD(d);
  }
  let offset = 0;
  if (day === 6) {
    // Saturday -> snap back to Friday (-1 day)
    offset = -1;
  } else {
    // Sunday (0) through Thursday (4) -> advance to upcoming Friday
    offset = (5 - day + 7) % 7;
  }
  const fri = new Date(d.getFullYear(), d.getMonth(), d.getDate() + offset, 12, 0, 0);
  return formatLocalYMD(fri);
}

export function getNextScheduleFriday(existingSchedules) {
  if (!existingSchedules || !Array.isArray(existingSchedules) || existingSchedules.length === 0) {
    return snapToFriday(new Date());
  }
  // Find highest toDate (which is a Thursday)
  const validToDates = existingSchedules
    .map((s) => s.toDate)
    .filter(Boolean)
    .sort();
  if (validToDates.length === 0) {
    return snapToFriday(new Date());
  }
  const latestTo = validToDates[validToDates.length - 1];
  const thuDate = parseLocalYMD(latestTo);
  // Next cycle starts immediately the next day: Friday (Thursday + 1 day)
  const nextFriDate = new Date(thuDate.getFullYear(), thuDate.getMonth(), thuDate.getDate() + 1, 12, 0, 0);
  return snapToFriday(nextFriDate);
}

export function getFollowingThursday(fridayYmd) {
  const fri = parseLocalYMD(fridayYmd);
  const thu = new Date(fri.getFullYear(), fri.getMonth(), fri.getDate() + 6, 12, 0, 0);
  return formatLocalYMD(thu);
}

export function getBookingStartDate(fridayYmd) {
  const fri = parseLocalYMD(fridayYmd);
  const wed = new Date(fri.getFullYear(), fri.getMonth(), fri.getDate() - 2, 12, 0, 0);
  return formatLocalYMD(wed);
}

export function getScheduleSevenDays(fromDateYmd) {
  const days = [];
  const start = parseLocalYMD(fromDateYmd);
  for (let i = 0; i < 7; i++) {
    const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i, 12, 0, 0);
    const ymd = formatLocalYMD(d);
    const dayName = d.toLocaleDateString('en-US', { weekday: 'short' });
    const dateDisplay = d.toLocaleDateString('en-US', { day: 'numeric', month: 'short' });
    days.push({
      index: i,
      isoDate: ymd,
      dayName,
      dateDisplay,
      fullLabel: `${dayName}, ${dateDisplay}`,
    });
  }
  return days;
}
