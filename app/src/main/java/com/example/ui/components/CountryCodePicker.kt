package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CountryCode
import com.example.domain.model.CountryCodes
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite

@Composable
fun CountryCodeSelectorChip(
  selectedCountry: CountryCode,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  testTag: String = "country_code_selector",
) {
  Surface(
    modifier =
      modifier
        .height(56.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag(testTag),
    shape = RoundedCornerShape(14.dp),
    color = SoftWhite,
    border = BorderStroke(1.dp, DividerGrey),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = selectedCountry.compactLabel,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MidnightNavy,
        maxLines = 1,
      )
      Icon(
        imageVector = Icons.Outlined.ArrowDropDown,
        contentDescription = "Select country code",
        tint = SlateGrey,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
fun CountryCodePickerDialog(
  selectedCountry: CountryCode,
  onSelect: (CountryCode) -> Unit,
  onDismiss: () -> Unit,
) {
  var query by remember { mutableStateOf("") }
  val filteredCountries =
    remember(query) {
      val q = query.trim().lowercase()
      if (q.isEmpty()) CountryCodes.ALL
      else
        CountryCodes.ALL.filter {
          it.name.lowercase().contains(q) ||
            it.dialCode.contains(q) ||
            it.isoCode.lowercase().contains(q)
        }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Select Country Code",
        style = MaterialTheme.typography.titleLarge,
        color = MidnightNavy,
      )
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        SearchBarField(
          query = query,
          onQueryChange = { query = it },
          placeholder = "Search country or code (+91)",
          testTag = "country_search_input",
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
        ) {
          items(filteredCountries, key = { it.isoCode }) { country ->
            val isSelected = country.isoCode == selectedCountry.isoCode
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .clickable {
                    onSelect(country)
                    onDismiss()
                  }
                  .padding(horizontal = 10.dp, vertical = 12.dp)
                  .testTag("country_option_${country.isoCode}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = country.flagEmoji,
                style = MaterialTheme.typography.titleMedium,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = country.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MidnightNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = country.dialCode,
                style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) ElectricBlue else SlateGrey,
              )
              if (isSelected) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                  imageVector = Icons.Outlined.Check,
                  contentDescription = "Selected",
                  tint = ElectricBlue,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            HorizontalDivider(color = DividerGrey.copy(alpha = 0.6f))
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close", color = ElectricBlue)
      }
    },
  )
}
